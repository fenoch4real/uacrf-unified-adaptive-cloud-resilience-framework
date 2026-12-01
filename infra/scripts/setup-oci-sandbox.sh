#!/usr/bin/env bash
set -euo pipefail

# UACRF Helper: Configure an Oracle Cloud Infrastructure (OCI) Compartment/Tenancy for Read-Only Discovery (S03)
# Uses local `oci` CLI if installed, otherwise falls back to Dockerized ghcr.io/oracle/oci-cli.
# Usage: ./infra/scripts/setup-oci-sandbox.sh <TENANCY_OCID> [REGION] [COMPARTMENT_OCID]

TENANCY_OCID="${1:-}"
REGION="${2:-us-ashburn-1}"
COMPARTMENT_OCID="${3:-${TENANCY_OCID}}"
GROUP_NAME="uacrf-discovery-ro"
POLICY_NAME="uacrf-discovery-ro-policy"

if [[ -z "${TENANCY_OCID}" ]]; then
  echo "Usage: $0 <TENANCY_OCID> [REGION] [COMPARTMENT_OCID]"
  exit 1
fi

run_oci() {
  if command -v oci >/dev/null 2>&1; then
    oci --region "${REGION}" "$@"
  else
    mkdir -p "${HOME}/.oci"
    docker run --rm -it \
      -v "${HOME}/.oci:/root/.oci" \
      ghcr.io/oracle/oci-cli:latest \
      --region "${REGION}" "$@"
  fi
}

echo "[UACRF-OCI] Ensuring read-only IAM group ${GROUP_NAME} exists..."
if ! run_oci iam group list --compartment-id "${TENANCY_OCID}" --name "${GROUP_NAME}" --query "data[0].id" --raw-output 2>/dev/null | grep -q "ocid1"; then
  run_oci iam group create \
    --compartment-id "${TENANCY_OCID}" \
    --name "${GROUP_NAME}" \
    --description "Least-privilege read-only group for UACRF S03 OCI discovery" >/dev/null
fi

STATEMENTS="[\"Allow group ${GROUP_NAME} to inspect all-resources in tenancy\", \"Allow group ${GROUP_NAME} to read metrics in tenancy\", \"Allow group ${GROUP_NAME} to read audit-events in tenancy\"]"
echo "[UACRF-OCI] Ensuring read-only IAM policy ${POLICY_NAME} exists..."
if ! run_oci iam policy list --compartment-id "${TENANCY_OCID}" --name "${POLICY_NAME}" --query "data[0].id" --raw-output 2>/dev/null | grep -q "ocid1"; then
  run_oci iam policy create \
    --compartment-id "${TENANCY_OCID}" \
    --name "${POLICY_NAME}" \
    --description "Read-only S03 discovery, monitoring, and audit access for UACRF" \
    --statements "${STATEMENTS}" >/dev/null
fi

echo ""
echo "[UACRF-OCI] IAM group & read-only policy ready!"
echo "If you have not already created an API key in ~/.oci/config:"
echo "  1. Open OCI Console -> Identity & Security -> Domains -> Default domain -> Users -> create/select uacrf-discovery-ro and add it to group ${GROUP_NAME}."
echo "  2. Open User -> API keys -> Add API key -> Generate API key pair, Download private key (~/.oci/uacrf_ro_api_key.pem, chmod 600), and click Add."
echo "  3. Save the Configuration File Preview as plain-text INI at ~/.oci/config (chmod 600; avoid macOS TextEdit .rtf format)."
echo ""
echo "Run UACRF S03 discovery-service connected to live OCI via native Request Signature v1:"
echo "  export UACRF_DISCOVERY_OCI_ENABLED=true"
echo "  export UACRF_DISCOVERY_OCI_REGION=${REGION}"
echo "  export UACRF_DISCOVERY_OCI_TENANCY=${TENANCY_OCID}"
echo "  export UACRF_DISCOVERY_OCI_COMPARTMENT=${COMPARTMENT_OCID}"
echo "  export UACRF_DISCOVERY_OCI_CONFIG_FILE=\"\$HOME/.oci/config\""
