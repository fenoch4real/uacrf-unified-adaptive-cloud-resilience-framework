#!/usr/bin/env bash
set -euo pipefail

# UACRF Multi-Cloud Complex Resilience Lab Orchestrator
# Works with local `terraform` OR falls back transparently to Dockerized `hashicorp/terraform:1.10.5`.
# Usage:
#   ./run-lab.sh check
#   ./run-lab.sh validate
#   ./run-lab.sh plan
#   ./run-lab.sh apply
#   ./run-lab.sh wire-uacrf
#   ./run-lab.sh chaos-drift
#   ./run-lab.sh destroy

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TF_IMAGE="${UACRF_TF_IMAGE:-hashicorp/terraform:1.10.5}"
EDGE_URL="${UACRF_EDGE_URL:-http://127.0.0.1:8080}"
TENANT_ID="${UACRF_TENANT_ID:-11111111-1111-7111-8111-111111111111}"
ENV_ID="${UACRF_ENV_ID:-22222222-2222-7222-8222-222222222222}"
ACTOR_ID="${UACRF_ACTOR_ID:-33333333-3333-7333-8333-333333333303}"

run_tf() {
  if command -v terraform >/dev/null 2>&1; then
    terraform -chdir="${SCRIPT_DIR}" "$@"
  else
    mkdir -p "${HOME}/.aws" "${HOME}/.config/gcloud" "${HOME}/.azure" "${HOME}/.oci"
    docker run --rm -i \
      -v "${SCRIPT_DIR}:/lab" \
      -v "${HOME}/.aws:/root/.aws" \
      -v "${HOME}/.config/gcloud:/root/.config/gcloud" \
      -v "${HOME}/.azure:/root/.azure" \
      -v "${HOME}/.oci:/root/.oci" \
      -e AWS_ACCESS_KEY_ID -e AWS_SECRET_ACCESS_KEY -e AWS_SESSION_TOKEN -e AWS_PROFILE -e AWS_DEFAULT_REGION \
      -e GOOGLE_APPLICATION_CREDENTIALS -e CLOUDSDK_CORE_PROJECT \
      -e ARM_CLIENT_ID -e ARM_CLIENT_SECRET -e ARM_TENANT_ID -e ARM_SUBSCRIPTION_ID \
      -e OCI_CLI_TENANCY -e OCI_CLI_USER -e OCI_CLI_FINGERPRINT -e OCI_CLI_KEY_FILE -e OCI_CLI_REGION \
      -w /lab \
      "${TF_IMAGE}" "$@"
  fi
}

ensure_tfvars() {
  if [ ! -f "${SCRIPT_DIR}/terraform.tfvars" ]; then
    echo "[LAB] No terraform.tfvars found — copying terraform.tfvars.example (enable_aws=true default)."
    cp "${SCRIPT_DIR}/terraform.tfvars.example" "${SCRIPT_DIR}/terraform.tfvars"
  fi
}

cmd_check() {
  echo "=== UACRF Multi-Cloud Lab Pre-Flight Check ==="
  command -v terraform >/dev/null 2>&1 && echo "Terraform: local ($(terraform version | head -n1))" || echo "Terraform: Docker fallback (${TF_IMAGE})"
  for bin in aws gcloud az oci curl python3 docker; do
    if command -v "${bin}" >/dev/null 2>&1; then
      echo "CLI ${bin}: installed"
    else
      echo "CLI ${bin}: not found (optional / Docker-backed where supported)"
    fi
  done
  if curl -fsS "${EDGE_URL}/actuator/health" >/dev/null 2>&1; then
    echo "UACRF EDGE01 (${EDGE_URL}): UP"
  else
    echo "UACRF EDGE01 (${EDGE_URL}): DOWN (start with: docker compose --profile uacrf up -d)"
  fi
}

cmd_validate() {
  echo "[LAB] Initializing providers without backend & validating HCL..."
  run_tf init -backend=false
  run_tf validate
  echo "[LAB] Validation succeeded cleanly."
}

cmd_plan() {
  ensure_tfvars
  run_tf init -upgrade=false
  run_tf plan -var-file=terraform.tfvars
}

cmd_apply() {
  ensure_tfvars
  run_tf init -upgrade=false
  run_tf apply -auto-approve -var-file=terraform.tfvars
  run_tf output -json > "${SCRIPT_DIR}/lab-outputs.json"
  echo "[LAB] Provisioned topology saved to ${SCRIPT_DIR}/lab-outputs.json"
  echo "[LAB] Next: run ./run-lab.sh wire-uacrf to feed real resources into live UACRF."
}

cmd_wire_uacrf() {
  if [ ! -f "${SCRIPT_DIR}/lab-outputs.json" ]; then
    echo "Missing lab-outputs.json. Run ./run-lab.sh apply first." >&2
    exit 1
  fi
  python3 - <<'PY' "${SCRIPT_DIR}/lab-outputs.json" "${EDGE_URL}" "${TENANT_ID}" "${ENV_ID}" "${ACTOR_ID}"
import json, sys, urllib.request, urllib.error

out_path, edge_url, tenant_id, env_id, actor_id = sys.argv[1:6]
outputs = json.load(open(out_path))
val = lambda k: (outputs.get(k) or {}).get("value")

def post(path, payload):
    req = urllib.request.Request(
        edge_url + path,
        data=json.dumps(payload).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            "X-UACRF-Tenant-Id": tenant_id,
            "X-UACRF-Environment-Id": env_id,
            "X-UACRF-Actor-Id": actor_id,
        },
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=15) as resp:
        return json.loads(resp.read().decode("utf-8") or "{}")

lab_id = val("lab_id") or "uacrf-lab"
aws = val("aws_summary")
gcp = val("gcp_summary")
azure = val("azure_summary")
oci = val("oci_summary")

if aws and aws.get("enabled"):
    conn = post("/v1/connections", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "connectionName": f"{lab_id}-aws-multiregion",
        "provider": "AWS",
        "accessLevel": "READ_ONLY",
        "telemetrySource": "AWS_TERRAFORM_LAB",
        "externalAccountId": aws["account_id"],
        "roleArnOrProfile": aws["discovery_role_arn"],
        "externalId": aws["external_id"],
        "regions": f"{aws['primary_region']},{aws['secondary_region']}",
        "continuousEnabled": True,
    })
    print(f"[AWS] Connected {conn.get('connectionId')}")
    res = post("/v1/inventory/normalize", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "provider": "AWS",
        "telemetrySource": "AWS_TERRAFORM_LAB",
        "persist": True,
        "assets": [
            {"resourceId": aws["lambda_primary_arn"], "nativeType": "aws::lambda::function", "displayName": "checkout-ingress", "serviceCanonicalId": "checkout-api", "region": aws["primary_region"], "availabilityZone": aws["primary_region"] + "a", "failureDomain": aws["shared_kms_arn"], "runtimeKind": "LAMBDA", "tags": {"uacrf_service": "checkout-api"}},
            {"resourceId": aws["lambda_dr_arn"], "nativeType": "aws::lambda::function", "displayName": "payment-authorizer-dr", "serviceCanonicalId": "payments-core", "region": aws["secondary_region"], "availabilityZone": aws["secondary_region"] + "a", "failureDomain": aws["shared_kms_arn"], "runtimeKind": "LAMBDA", "tags": {"uacrf_service": "payments-core"}},
            {"resourceId": aws["ai_agent_arn"], "nativeType": "aws::lambda::function", "displayName": "ai-triage-agent", "serviceCanonicalId": "ai-triage-agent", "region": aws["primary_region"], "availabilityZone": aws["primary_region"] + "a", "failureDomain": aws["shared_kms_arn"], "runtimeKind": "LAMBDA", "tags": {"uacrf_service": "ai-triage-agent", "uacrf_workload_kind": "AGENT"}},
            {"resourceId": aws["shared_kms_arn"], "nativeType": "aws::kms::key", "displayName": "shared-settlement-cmk", "serviceCanonicalId": "payments-core", "region": aws["primary_region"], "failureDomain": aws["shared_kms_arn"], "runtimeKind": "KMS", "tags": {"uacrf_service": "payments-core", "uacrf_spof_trap": "KMS_KEY"}},
            {"resourceId": f"arn:aws:route53:::hostedzone/{aws['shared_route53_zone']}", "nativeType": "aws::route53::hostedzone", "displayName": "global-checkout-dns", "serviceCanonicalId": "checkout-api", "region": "global", "failureDomain": aws["shared_route53_zone"], "runtimeKind": "DNS", "tags": {"uacrf_service": "checkout-api", "uacrf_spof_trap": "DNS"}},
            {"resourceId": aws["orders_queue_url"], "nativeType": "aws::sqs::queue", "displayName": "orders-primary-sqs", "serviceCanonicalId": "checkout-api", "region": aws["primary_region"], "failureDomain": aws["shared_kms_arn"], "runtimeKind": "SQS", "tags": {"uacrf_service": "checkout-api"}},
            {"resourceId": aws["orders_dlq_url"], "nativeType": "aws::sqs::queue", "displayName": "orders-dlq-sqs", "serviceCanonicalId": "settlement-worker", "region": aws["primary_region"], "failureDomain": aws["shared_kms_arn"], "runtimeKind": "SQS", "tags": {"uacrf_service": "settlement-worker"}},
            {"resourceId": f"arn:aws:dynamodb:{aws['primary_region']}:{aws['account_id']}:table/{aws['dynamodb_table']}", "nativeType": "aws::dynamodb::table", "displayName": aws["dynamodb_table"], "serviceCanonicalId": "checkout-api", "region": aws["primary_region"], "failureDomain": aws["shared_kms_arn"], "runtimeKind": "DYNAMODB", "tags": {"uacrf_service": "checkout-api"}},
            {"resourceId": f"arn:aws:s3:::{aws['primary_bucket']}", "nativeType": "aws::s3::bucket", "displayName": aws["primary_bucket"], "serviceCanonicalId": "payments-core", "region": aws["primary_region"], "failureDomain": aws["shared_kms_arn"], "runtimeKind": "S3", "tags": {"uacrf_service": "payments-core"}},
            {"resourceId": f"arn:aws:s3:::{aws['dr_bucket']}", "nativeType": "aws::s3::bucket", "displayName": aws["dr_bucket"], "serviceCanonicalId": "settlement-worker", "region": aws["secondary_region"], "failureDomain": aws["shared_kms_arn"], "runtimeKind": "S3", "tags": {"uacrf_service": "settlement-worker"}},
        ],
    })
    print(f"[AWS] Normalized {res.get('assetsNormalized', 0)} real resources into S03 -> Promotion Inbox / Graph.")

if gcp and gcp.get("enabled"):
    conn = post("/v1/connections", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "connectionName": f"{lab_id}-gcp-multiregion",
        "provider": "GCP",
        "accessLevel": "READ_ONLY",
        "telemetrySource": "GCP_TERRAFORM_LAB",
        "externalAccountId": gcp["project_id"],
        "roleArnOrProfile": gcp["discovery_sa_email"],
        "regions": f"{gcp['primary_region']},{gcp['secondary_region']}",
        "continuousEnabled": True,
    })
    print(f"[GCP] Connected {conn.get('connectionId')}")
    res = post("/v1/inventory/normalize", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "provider": "GCP",
        "telemetrySource": "GCP_TERRAFORM_LAB",
        "persist": True,
        "assets": [
            {"resourceId": gcp["cloud_run_primary"], "nativeType": "run.googleapis.com/service", "displayName": "fraud-scorer-primary", "serviceCanonicalId": "payments-core", "region": gcp["primary_region"], "failureDomain": gcp["shared_runtime_sa"], "runtimeKind": "CLOUD_RUN", "tags": {"uacrf_service": "payments-core"}},
            {"resourceId": gcp["cloud_run_dr"], "nativeType": "run.googleapis.com/service", "displayName": "fraud-scorer-dr", "serviceCanonicalId": "payments-core", "region": gcp["secondary_region"], "failureDomain": gcp["shared_runtime_sa"], "runtimeKind": "CLOUD_RUN", "tags": {"uacrf_service": "payments-core"}},
            {"resourceId": gcp["cloud_run_ai"], "nativeType": "run.googleapis.com/service", "displayName": "ai-concierge-proxy", "serviceCanonicalId": "ai-concierge", "region": gcp["primary_region"], "failureDomain": gcp["shared_runtime_sa"], "runtimeKind": "CLOUD_RUN", "tags": {"uacrf_service": "ai-concierge"}},
            {"resourceId": gcp["shared_runtime_sa"], "nativeType": "iam.googleapis.com/serviceaccount", "displayName": "shared-runtime-sa", "serviceCanonicalId": "payments-core", "region": "global", "failureDomain": gcp["shared_runtime_sa"], "runtimeKind": "IAM", "tags": {"uacrf_service": "payments-core", "uacrf_spof_trap": "IDP"}},
            {"resourceId": gcp["shared_dns_zone"], "nativeType": "dns.googleapis.com/managedzone", "displayName": "global-payments-dns", "serviceCanonicalId": "payments-core", "region": "global", "failureDomain": gcp["shared_dns_zone"], "runtimeKind": "CLOUD_DNS", "tags": {"uacrf_service": "payments-core", "uacrf_spof_trap": "DNS"}},
            {"resourceId": gcp["pubsub_topic"], "nativeType": "pubsub.googleapis.com/topic", "displayName": "settlement-events", "serviceCanonicalId": "settlement-worker", "region": gcp["primary_region"], "failureDomain": gcp["shared_runtime_sa"], "runtimeKind": "PUBSUB", "tags": {"uacrf_service": "settlement-worker"}},
            {"resourceId": f"gs://{gcp['artifacts_bucket']}", "nativeType": "storage.googleapis.com/bucket", "displayName": gcp["artifacts_bucket"], "serviceCanonicalId": "settlement-worker", "region": "US", "failureDomain": gcp["shared_runtime_sa"], "runtimeKind": "GCS", "tags": {"uacrf_service": "settlement-worker"}},
        ],
    })
    print(f"[GCP] Normalized {res.get('assetsNormalized', 0)} real resources into S03 -> Promotion Inbox / Graph.")

if azure and azure.get("enabled"):
    conn = post("/v1/connections", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "connectionName": f"{lab_id}-azure-multiregion",
        "provider": "AZURE",
        "accessLevel": "READ_ONLY",
        "telemetrySource": "AZURE_TERRAFORM_LAB",
        "externalAccountId": azure["subscription_id"],
        "compartmentOrScope": azure["resource_group"],
        "roleArnOrProfile": azure["entra_client_id"],
        "regions": f"{azure['primary_location']},{azure['secondary_location']}",
        "continuousEnabled": True,
    })
    print(f"[AZURE] Connected {conn.get('connectionId')}")
    res = post("/v1/inventory/normalize", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "provider": "AZURE",
        "telemetrySource": "AZURE_TERRAFORM_LAB",
        "persist": True,
        "assets": [
            {"resourceId": azure["function_app"], "nativeType": "microsoft.web/sites", "displayName": "claims-webhook-fn", "serviceCanonicalId": "claims-gateway", "region": azure["primary_location"], "failureDomain": azure["shared_key_vault"], "runtimeKind": "AZURE_FUNCTIONS", "tags": {"uacrf:service": "claims-gateway"}},
            {"resourceId": azure["ai_function_app"], "nativeType": "microsoft.web/sites", "displayName": "ai-claims-agent", "serviceCanonicalId": "ai-claims-agent", "region": azure["primary_location"], "failureDomain": azure["shared_key_vault"], "runtimeKind": "AZURE_FUNCTIONS", "tags": {"uacrf:service": "ai-claims-agent", "uacrf:workload_kind": "AGENT"}},
            {"resourceId": azure["servicebus_ns"], "nativeType": "microsoft.servicebus/namespaces", "displayName": azure["servicebus_ns"], "serviceCanonicalId": "claims-gateway", "region": azure["primary_location"], "failureDomain": azure["shared_key_vault"], "runtimeKind": "SERVICE_BUS", "tags": {"uacrf:service": "claims-gateway"}},
            {"resourceId": azure["storage_account"], "nativeType": "microsoft.storage/storageaccounts", "displayName": azure["storage_account"], "serviceCanonicalId": "claims-gateway", "region": azure["primary_location"], "failureDomain": azure["shared_key_vault"], "runtimeKind": "AZURE_BLOB", "tags": {"uacrf:service": "claims-gateway"}},
        ],
    })
    print(f"[AZURE] Normalized {res.get('assetsNormalized', 0)} real resources into S03 -> Promotion Inbox / Graph.")

if oci and oci.get("enabled"):
    conn = post("/v1/connections", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "connectionName": f"{lab_id}-oci",
        "provider": "OCI",
        "accessLevel": "READ_ONLY",
        "telemetrySource": "OCI_TERRAFORM_LAB",
        "externalAccountId": oci["tenancy_ocid"],
        "compartmentOrScope": oci["compartment_ocid"],
        "roleArnOrProfile": oci["discovery_group"],
        "regions": oci["region"],
        "continuousEnabled": True,
    })
    print(f"[OCI] Connected {conn.get('connectionId')}")
    res = post("/v1/inventory/normalize", {
        "tenantId": tenant_id,
        "environmentId": env_id,
        "provider": "OCI",
        "telemetrySource": "OCI_TERRAFORM_LAB",
        "persist": True,
        "assets": [
            {"resourceId": oci["worm_bucket"], "nativeType": "oci:objectstorage:bucket", "displayName": oci["worm_bucket"], "serviceCanonicalId": "ledger-archive", "region": oci["region"], "failureDomain": oci["vault_id"], "runtimeKind": "OCI_OSS", "tags": {"uacrf_service": "ledger-archive"}},
            {"resourceId": oci["stream_id"], "nativeType": "oci:streaming:stream", "displayName": "ledger-archive-stream", "serviceCanonicalId": "ledger-archive", "region": oci["region"], "failureDomain": oci["vault_id"], "runtimeKind": "OCI_STREAMING", "tags": {"uacrf_service": "ledger-archive"}},
            {"resourceId": oci["ai_stream_id"], "nativeType": "oci:streaming:stream", "displayName": "ai-ledger-advisor", "serviceCanonicalId": "ai-ledger-advisor", "region": oci["region"], "failureDomain": oci["vault_id"], "runtimeKind": "OCI_STREAMING", "tags": {"uacrf_service": "ai-ledger-advisor", "uacrf_workload_kind": "AGENT"}},
        ],
    })
    print(f"[OCI] Normalized {res.get('assetsNormalized', 0)} real resources into S03 -> Promotion Inbox / Graph.")

print("[LAB] Done. Open http://127.0.0.1:8081/services#promotion-inbox and http://127.0.0.1:8081/dependencies")
PY
}

cmd_chaos_drift() {
  echo "[LAB] Injecting live telemetry fault signal against complex lab services -> check :8081/control"
  curl -fsS -X POST "${EDGE_URL}/v1/telemetry/events" \
    -H "Content-Type: application/json" \
    -H "X-UACRF-Tenant-Id: ${TENANT_ID}" \
    -H "X-UACRF-Environment-Id: ${ENV_ID}" \
    -H "X-UACRF-Actor-Id: ${ACTOR_ID}" \
    -d "{
      \"tenantId\": \"${TENANT_ID}\",
      \"environmentId\": \"${ENV_ID}\",
      \"subjectCanonicalId\": \"checkout-api\",
      \"provider\": \"AWS\",
      \"signalType\": \"METRIC_DEGRADATION\",
      \"metricName\": \"http_5xx_rate\",
      \"value\": 14.5,
      \"unit\": \"percent\",
      \"threshold\": 2.0,
      \"severity\": \"CRITICAL\",
      \"telemetrySource\": \"AWS_CLOUDWATCH_LIVE\",
      \"dimensions\": {\"spof_trap\": \"shared_kms_and_route53\", \"region\": \"us-east-1\"}
    }" && echo ""
}

cmd_destroy() {
  ensure_tfvars
  run_tf init -upgrade=false
  run_tf destroy -auto-approve -var-file=terraform.tfvars
  rm -f "${SCRIPT_DIR}/lab-outputs.json"
  echo "[LAB] All provisioned multi-cloud testbed resources destroyed cleanly."
}

case "${1:-}" in
  check)       cmd_check ;;
  validate)    cmd_validate ;;
  plan)        cmd_plan ;;
  apply)       cmd_apply ;;
  wire-uacrf)  cmd_wire_uacrf ;;
  chaos-drift) cmd_chaos_drift ;;
  destroy)     cmd_destroy ;;
  *)
    echo "Usage: $0 {check|validate|plan|apply|wire-uacrf|chaos-drift|destroy}"
    exit 1
    ;;
esac
