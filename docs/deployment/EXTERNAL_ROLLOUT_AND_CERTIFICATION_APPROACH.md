# UACRF External Rollout, Activation & Certification Approach (`Deploy -> Live Cloud/AI -> Phase E4`)

> **Purpose:** Step-by-step execution runbook for everything outside the local repository build — provisioning target multi-cloud infrastructure, activating live customer cloud/AI/webhook credentials, validating cluster-scale SLAs and continuity drills, enabling controlled live cloud recovery, and executing Phase E4 organizational & regulatory certifications.
>
> **Prerequisite Baseline:** All `103/103` functional requirements (`FR-*`), UI screens (`UX01` `31` registered routes across `26` page components), `control-core` Spring Modulith + isolated gateway/discovery/recovery/advisory pods (`8` Maven child modules / `9` reactor artifacts including parent POM), `42`-spec live-stack Playwright WCAG 2.2 AA automated suite, CI Golden LLM Regression gate (`US-04-05`), local concurrent performance smoke gate, clean-database restore drill, and SSDF CI security gates are implemented in code (`docs/traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md`).
>
> **Phases:** [1. Cloud Infra & IAM](#phase-1-multi-cloud-infrastructure-kms--identity-provisioning-infraterraform) · [2. Live Credentials](#phase-2-service-credential--feature-activation-s03-s04-s09-s14) · [3. Cluster, Load & PITR](#phase-3-kubernetes-cluster-deployment-performance-k6--continuity-pitr) · [4. Live Recovery Cutover](#phase-4-controlled-cutover-to-live-cloud-recovery-s10--s11) · [5. Org & Audits (`E4`)](#phase-5-organizational-onboarding--external-phase-e4-certifications)

---

## End-to-End Execution Sequence

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    P1["Phase 1: Cloud Infra, KMS & Read-Only IAM (Terraform)"] --> P2["Phase 2: Live Service Credentials (S03, S04, S09, S14)"]
    P2 --> P3["Phase 3: Kubernetes Cluster, Scale k6 & PITR Continuity"]
    P3 --> P4["Phase 4: Controlled Live Recovery Cutover (S10 / S11)"]
    P4 --> P5["Phase 5: Organizational Onboarding & Phase E4 Audits"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class P4 coreStyle;
    class P2 advisoryStyle;
    class P1 storageStyle;
```

| Execution Phase | Target Gate / RTM Items Closed | Environment Prerequisites |
|---|---|---|
| **Phase 1 — Multi-Cloud Infra & Identities** | `NFR-SEC-002`, `NFR-SEC-003`, `NFR-PRI-001` | Target AWS, GCP, Azure, OCI accounts + Terraform >= 1.6 |
| **Phase 2 — Live Service Credential Activation** | `INF-*`, `PLT-*`, `AI-MODEL`, `FR-UI-002`, `NFR-OBS-001` | Cloud secrets manager / Vault / Kubernetes Secrets + LLM API keys |
| **Phase 3 — Cluster Deploy, Load (`k6`) & PITR** | `NFR-AVL-001`, `NFR-PRF-001`, `NFR-PRF-002`, `NFR-RPO-001` | Kubernetes cluster with Istio (`STRICT` mTLS), Keycloak OIDC, PostgreSQL 17, Neo4j 5.26, Kafka, Temporal, OPA |
| **Phase 4 — Live Cloud Recovery Cutover** | `FR-WFL-002`, `FR-TST-001`, `F01–F14` live drills | Separate `S11` least-privilege execution identities + Staging target allowlists |
| **Phase 5 — Org Governance & External Audits (`E4`)** | `NFR-OPS-002`, `NFR-ACC-001`, `REG-SOC2`..`REG-SSDF` | Named human owners, external CPA / QSA / 3PAO / registrar engagements |

---

## Phase 1: Multi-Cloud Infrastructure, KMS & Identity Provisioning (`infra/terraform/`)

Strict identity separation (`NFR-SEC-003`) requires two **distinct** identity sets per cloud:
1. **Read-Only Discovery (`S03`)**: Zero mutation permissions.
2. **Bounded Recovery Execution (`S11`)**: Scoped strictly to pre-approved target clusters/services, activated only in Phase 4 alongside `P3` single-use tokens.

### 1.1 Provision Shared KMS & Sovereign WORM Evidence Storage
1. Inspect variables in `infra/terraform/variables.tf` (`environment`, `enable_aws`, `enable_gcp`, `enable_azure`, `enable_oci`, `worm_retention_days`).
2. Populate a private `terraform.tfvars` outside Git (or inject via HCP Terraform / GitHub OIDC runner) and run Terraform against `infra/terraform/main.tf`:
   ```bash
   cd infra/terraform
   terraform init
   terraform plan -var="environment=prod" -var="worm_retention_days=365" -out=uacrf.tfplan
   terraform apply uacrf.tfplan
   ```
3. Record the provisioned immutable storage and KMS outputs:
   - **AWS:** `aws_kms_key.uacrf_cmk` + `aws_s3_bucket.uacrf_evidence_worm` (Object Lock)
   - **GCP:** `google_storage_bucket.uacrf_gcp_evidence_worm` (Bucket Lock)
   - **Azure:** `azurerm_storage_account.uacrf_azure_worm` (Immutable Blob)
   - **OCI:** `oci_objectstorage_bucket.uacrf_oci_worm` (Retention Rules)

### 1.2 Provision Read-Only Discovery (`S03`) Per Cloud Provider
Either run the sandbox Terraform submodules (`infra/terraform/aws-sandbox-discovery`, `gcp-sandbox-discovery`, `azure-sandbox-discovery`, `oci-sandbox-discovery`) or use the repo CLI helpers cleanly (all keys stored outside Git, e.g., `~/.config/` or enterprise secret manager):

- **AWS (`setup-aws-sandbox.sh`):**
  ```bash
  ./infra/scripts/setup-aws-sandbox.sh us-east-1
  ```
- **GCP (`setup-gcp-sandbox.sh`):**
  ```bash
  ./infra/scripts/setup-gcp-sandbox.sh <GCP_PROJECT_ID>
  ```
- **Azure (`setup-azure-sandbox.sh`):**
  ```bash
  ./infra/scripts/setup-azure-sandbox.sh <AZURE_SUBSCRIPTION_ID>
  ```
- **OCI (`setup-oci-sandbox.sh`):**
  ```bash
  ./infra/scripts/setup-oci-sandbox.sh <TENANCY_OCID> us-ashburn-1 <COMPARTMENT_OCID>
  ```

> **Production Hardening Note:** For production Kubernetes deployments (`EKS`, `GKE`, `AKS`, `OKE`), replace long-lived static JSON/API keys with native workload federation (`IAM Roles for Service Accounts`, `GCP Workload Identity`, `Azure Workload Identity / Managed Identity`, `OCI Instance Principal`).
>
> **Need a Full Multi-Region Workload Testbed First?** Use [`infra/terraform/complex-multicloud-lab/`](../../infra/terraform/complex-multicloud-lab/README.md) (`./run-lab.sh apply` + `wire-uacrf` + `chaos-drift` + `destroy`) to provision real multi-region `AWS`/`GCP`/`Azure`/`OCI` resources with intentional `KMS_KEY`/`IDP`/`DNS` shared-fate traps inside your own cloud accounts without altering production workloads.

---

## Phase 2: Service Credential & Feature Activation (`S03`, `S04`, `S09`, `S14`)

Inject these environment variables via Kubernetes `Secret` / External Secrets Operator / Vault Agent rather than editing repository YAML files.

### 2.1 Multi-Cloud Discovery (`S03` — `discovery-service`, port `8084`)
Refer to `services/discovery-service/src/main/resources/application.yml` for full defaults:

| Capability | Required Environment Variables |
|---|---|
| **Downstream Forwarding & Streaming** | `UACRF_DISCOVERY_FORWARD=true`, `UACRF_DISCOVERY_STREAMING_SCHEDULER_ENABLED=true`, `UACRF_DISCOVERY_STREAMING_DEFAULT_CONTINUOUS=true`, `UACRF_DISCOVERY_STREAMING_TICK_MS=15000` |
| **AWS Discovery** | `UACRF_DISCOVERY_AWS_ENABLED=true`, `UACRF_DISCOVERY_AWS_REGION=<region>`, `UACRF_DISCOVERY_AWS_AUTH_MODE=IAM_ASSUME_ROLE`, `UACRF_DISCOVERY_AWS_ROLE_ARN=<arn>`, `UACRF_DISCOVERY_AWS_EXTERNAL_ID=<ext-id>` *(or `UACRF_DISCOVERY_AWS_CREDENTIALS_FILE` / `PROFILE`)* |
| **GCP Discovery** | `UACRF_DISCOVERY_GCP_ENABLED=true`, `UACRF_DISCOVERY_GCP_PROJECT=<project-id>`, `UACRF_DISCOVERY_GCP_AUTH_MODE=WORKLOAD_IDENTITY` *(or `GOOGLE_APPLICATION_CREDENTIALS=<path>`)* |
| **Azure Discovery** | `UACRF_DISCOVERY_AZURE_ENABLED=true`, `UACRF_DISCOVERY_AZURE_SUB=<subscription-id>`, `UACRF_DISCOVERY_AZURE_AUTH_MODE=SERVICE_PRINCIPAL`, `UACRF_DISCOVERY_AZURE_TENANT_ID`, `UACRF_DISCOVERY_AZURE_CLIENT_ID`, `UACRF_DISCOVERY_AZURE_CLIENT_SECRET` *(or `UACRF_DISCOVERY_AZURE_CREDENTIALS_FILE`)* |
| **OCI Discovery** | `UACRF_DISCOVERY_OCI_ENABLED=true`, `UACRF_DISCOVERY_OCI_TENANCY=<ocid>`, `UACRF_DISCOVERY_OCI_COMPARTMENT=<ocid>`, `UACRF_DISCOVERY_OCI_REGION=<region>`, `UACRF_DISCOVERY_OCI_AUTH_MODE=API_KEY_SIGNATURE`, `UACRF_DISCOVERY_OCI_USER_OCID`, `UACRF_DISCOVERY_OCI_FINGERPRINT`, `UACRF_DISCOVERY_OCI_KEY_FILE` *(or `UACRF_DISCOVERY_OCI_CONFIG_FILE`)* |
| **OTel Telemetry Collector** | `UACRF_DISCOVERY_OTEL_ENABLED=true`, `UACRF_DISCOVERY_OTEL_ENDPOINT=http://otel-collector:4318` |

**Verification:** Open `/settings/connections` in `UX01` (`:8080`), click **Verify IAM Boundary** to confirm `VERIFIED_READ_ONLY` + `ExternalId` checks, or query `/v1/inventory` through `EDGE01` (`:8080`) and confirm assets ingest cleanly with `PiiPhiScrubber` active.

### 2.2 Immutable WORM Evidence & FIPS Cryptography (`S04` / `S07` / `S10`)
- **`control-core` Evidence Module (`S04`, port `8082`):**
  - `UACRF_MINIO_ENDPOINT=<https://s3-or-minio-worm-endpoint>`
  - `UACRF_MINIO_BUCKET=<worm-bucket-name>`
  - `UACRF_EVIDENCE_FORWARD_OBJECTIVES=true`
- **FIPS 140-3 RSA >= 3072-bit Enforcement (`control-core` `assessment` / `policy` modules, `uacrf-crypto`):**
  - `UACRF_FIPS_MODE=true`

### 2.3 Enterprise LLM Advisory Activation (`S09` — `advisory-service`, port `8092`)
`S09` ships safe-by-default in `DETERMINISTIC` mode (`UACRF_LLM_ENABLED=false`). To enable sandboxed external AI synthesis (while preserving SSRF protection, PII scrubbing, P7 Critic dissent arbitration, and non-authoritative boundaries):

| Provider Value (`UACRF_LLM_PROVIDER`) | Required Environment Variables |
|---|---|
| `OPENAI` | `UACRF_LLM_ENABLED=true`, `UACRF_LLM_API_KEY=<key>`, `UACRF_OPENAI_URL=<endpoint>`, `UACRF_OPENAI_MODEL=gpt-4o-mini` |
| `AMAZON_BEDROCK` | `UACRF_LLM_ENABLED=true`, `UACRF_BEDROCK_REGION=<region>`, `UACRF_BEDROCK_MODEL_ID=<model-id>` |
| `AZURE_OPENAI` | `UACRF_LLM_ENABLED=true`, `UACRF_LLM_API_KEY=<key>`, `UACRF_AZURE_OPENAI_URL=<endpoint>`, `UACRF_AZURE_OPENAI_DEPLOYMENT=<deployment>` |
| `GOOGLE_VERTEX` | `UACRF_LLM_ENABLED=true`, `UACRF_GCP_VERTEX_PROJECT=<project>`, `UACRF_GCP_VERTEX_LOCATION=<region>`, `UACRF_GCP_VERTEX_MODEL=<model>`, `UACRF_LLM_GOOGLE_CREDENTIALS_FILE=<path>` |
| `OCI_GENAI` | `UACRF_LLM_ENABLED=true`, `UACRF_OCI_GENAI_REGION=<region>`, `UACRF_OCI_COMPARTMENT_OCID=<ocid>`, `UACRF_OCI_GENAI_MODEL_ID=<model-id>` |

**Verification:** Trigger an advisory orchestration run on `/advisory` (`UX01`) and confirm `OrchestrationRunService` records provider metadata + P7 Critic/Arbiter provenance without PII leakage.

### 2.4 Live Signed CloudEvents Webhooks & Self-Serve Stripe Billing (`S14` — `control-core` `reporting`, port `8082` / host `8096`)
`WebhookDeliveryDispatcher` signs outbound CloudEvents (`X-UACRF-Signature` HMAC-SHA256) and blocks loopback/private/metadata targets. `CommercialBillingService` (`V6__billing_subscriptions_and_invoices.sql`) manages tenant SKU plans (supporting runtime base-price overrides via `uacrf.billing.catalog-overrides-json` / `UACRF_BILLING_CATALOG_OVERRIDES_JSON`), metered invoices, ERP webhook push, and toggle-gated Stripe Checkout & HMAC-SHA256 webhooks (`/settings/billing` in `UX01`).
1. **Outbound Webhooks & ERP Sync:** Enable live HTTP delivery via `UACRF_REPORTING_WEBHOOKS_LIVE_DISPATCH=true` (`uacrf.reporting.webhooks.live-dispatch`), register HTTPS customer/ERP endpoints via `/settings/webhooks` or `POST /v1/reporting/webhooks`, send a signed test ping (`POST /v1/reporting/webhooks/{webhookId}/test`), and push unsettled/paid invoices via `POST /v1/reporting/billing/erp-push` (`uacrf.billing.erp_synced`).
2. **Stripe Checkout & Webhook Cutover:** Local/CI environments default safely to local sandbox checkout (`SANDBOX_SIMULATION`, `UACRF_STRIPE_LIVE_ENABLED=false`, Helm `billing.stripeLiveEnabled: false`). Operators can configure **both Test (`sk_test_*`) and Live (`sk_live_*`) API keys + webhook signing secrets (`whsec_*`) directly from `/settings/billing` in `UX01`** (stored AES-256-GCM encrypted in `V7` `reporting.billing_gateway_config` with masked hints only; set `UACRF_BILLING_CONFIG_KEY` in production to a rotated encryption secret) **or** via environment variables / Kubernetes Secrets (note: live `STRIPE_LIVE` `sk_live_*` charges and production `whsec_*` webhook delivery remain **pending** live Stripe account cutover):
   - Create Kubernetes secret `uacrf-stripe-secrets` (`stripe-api-key`, `stripe-webhook-secret`) and set `--set billing.stripeLiveEnabled=true --set billing.publicBaseUrl=https://<portal-host>` (mapping `UACRF_STRIPE_LIVE_ENABLED=true`, `UACRF_STRIPE_API_KEY`, `UACRF_STRIPE_WEBHOOK_SECRET`, `UACRF_BILLING_PUBLIC_BASE_URL`).
   - Live `STRIPE_TEST` (`sk_test_*`) Hosted Checkout session creation (`https://checkout.stripe.com/...` via **Create Stripe Checkout** / **Open Stripe Checkout ↗** in `/settings/billing`) is verified; run `stripe listen` / production webhook delivery verification with your `whsec_*` secret before switching `STRIPE_TEST` → `STRIPE_LIVE` (`sk_live_*`).
   - Point Stripe webhook delivery to `https://<edge-host>/v1/reporting/billing/stripe-webhook` (`EdgeSecurityConfig` permits this unauthenticated route so HMAC-SHA256 `Stripe-Signature` validation executes inside `S14`).

### 2.5 Optional: Toggle-Gated Keras 3 + Ray ML Trainer & Serve (`services/ml-trainer`, port `8094`)
By default, ML training is **disabled** in both `services/ml-trainer` and `control-core` (`knowledge` module, `UACRF_ML_TRAINING_ENABLED=false`). When opting in for customer predictive modeling (`FR-ADP-001/002`):
1. Start the separate Python container alongside core infrastructure:
   ```bash
   UACRF_ML_TRAINING_ENABLED=true docker compose --profile ml-training up -d ml-trainer
   ```
2. Set `UACRF_ML_TRAINING_ENABLED=true` and `UACRF_ML_TRAINER_URL=http://ml-trainer:8094` (or in Helm enable `--set mlTrainer.enabled=true --set mlTrainer.datasetBaseUri=<s3-or-gcs-parquet-uri>`, which provisions `uacrf-ml-trainer` via `infra/helm/uacrf/templates/ml-trainer.yaml` and sets `UACRF_ML_REQUIRE_LIVE_DATASET=true`).
3. Switch the per-tenant training toggle **ON** inside `UX01` (`/models`) or via `POST /v1/models/training-policy`.
4. **Live Cluster Target Config:** Point `UACRF_ML_DATASET_BASE_URI` (S3/GCS Parquet exports) or `UACRF_TELEMETRY_DB_URL` (verified `S03`/`S04` PostgreSQL read-only DSN) at your customer telemetry store; seeded fallback is rejected automatically (`422 LIVE_DATASET_REQUIRED`) when `UACRF_ML_REQUIRE_LIVE_DATASET=true`. Every trained model still enters `SHADOW` and auto-demotes if live `driftScore > 0.15`.

---

## Phase 3: Kubernetes Cluster Deployment, Performance (`k6`) & Continuity (`PITR`)

### 3.1 Build, Sign & Deploy via Helm (`infra/helm/uacrf/`) or OCI Single-Host Compose (`.github/workflows/deploy-oci.yml`)
1. **Verify SSDF Supply-Chain Pipeline (`.github/workflows/ci.yml`):** Push or release on `main` to execute Gitleaks secret scanning, Trivy filesystem/IaC scans, CodeQL Java SAST, `mvn -B verify`, CycloneDX SBOM generation (`target/bom.*`), Cosign artifact signing readiness, `collect-soc2-evidence.sh`, and Playwright WCAG 2.2 AA verification. *(Single-VM ARM64 staging/pilot hosts such as OCI Always Free Ampere A1 can also deploy via Caddy HTTPS + strict Keycloak OIDC + `openpolicyagent/opa:1.0.0-static` triggered manually by `.github/workflows/deploy-oci.yml`; see `docs/deployment/LOCAL_AND_TARGET_INFRA.md` §4.4.1–4.4.2.)*
2. **Provision Runtime Dependencies in Target Private VPC/VCN:**
   - PostgreSQL 17 Multi-AZ (with WAL archiving, `FORCE ROW LEVEL SECURITY` migrations across all `12` stateful schemas — `9` Spring Modulith schemas in `control-core` plus `discovery`, `recovery`, and `advisory` — and **`max_connections >= 300–500`** or bounded `SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE` so `control-core`, `discovery-service`, `recovery-service`, `advisory-service`, Temporal, and Keycloak never exhaust client slots; also verify `init-databases.sql` creates all required logical databases cleanly)
   - Neo4j 5.26 Enterprise Cluster
   - Kafka / Redpanda TLS cluster
   - Open Policy Agent (`policies/baseline.rego`, automatically deployed as a `127.0.0.1:8181` sidecar alongside `control-core` when `opa.enabled=true` in `infra/helm/uacrf/values.yaml`, with `strictFailClosed=true` and optional remote signed bundle via `opa.bundleUrl`)
   - Temporal server + worker namespace
   - Keycloak / Corporate OIDC IdP (`https://<idp-host>/realms/uacrf/protocol/openid-connect/certs`)
   - Istio Service Mesh + Prometheus / OTel Collector (`infra/otel/otel-collector-config.yaml`)
3. **Deploy Helm Chart (`infra/helm/uacrf/`):**
   Inspect `infra/helm/uacrf/values.yaml` (`global.fipsEnabled: true`, `global.mtlsStrict: true`, `global.sandboxFlushEnabled: false`, `opa.enabled: true`, `opa.strictFailClosed: true`, `opa.decisionLogsConsole: true`, `replicas: 2`, `minAvailable: 1`, `NetworkPolicy` default-deny ingress, Istio `PeerAuthentication STRICT`, `PodDisruptionBudget`):
   ```bash
   helm upgrade --install uacrf ./infra/helm/uacrf \
     --namespace uacrf-prod --create-namespace \
     --set global.imageRegistry=<your-signed-registry> \
     --set global.imageTag=<pinned-digest-or-release> \
     --set oauth2.jwtEnabled=true \
     --set oauth2.jwkSetUri=https://<corporate-oidc-host>/realms/uacrf/protocol/openid-connect/certs \
     --set opa.enabled=true \
     --set opa.strictFailClosed=true
   ```
   Optionally supply `--set opa.bundleUrl=https://<signed-bundle-origin>` and `--set opa.bundleResource=uacrf/authz-bundle.tar.gz` to pull signed enterprise Rego extension bundles instead of the packaged `uacrf-opa-policies` ConfigMap, then confirm `GET /v1/policy/status` reports `opaEnabled: true`, `strictFailClosed: true`, and `opaReachable: true`.

### 3.1b Keycloak OIDC & Identity Federation Activation (`NFR-SEC-001`, `FR-UI-005`)
1. **OIDC Login, RP-Initiated Sign Out & In-Process BFF on `UX01` (`edge-gateway` `@Order(2)`):** `EdgeSecurityConfig`, `EdgeProxyController`, and `PortalController` implement Keycloak OAuth2 Authorization Code + PKCE login (`uacrf.ux.security.oidc-enabled=true` by default in Helm, `oauth2.uxOidcEnabled: true`, branded via `infra/keycloak/themes/uacrf` [`loginTheme: "uacrf"`]), resolve claims directly inside the unified edge tier without an extra HTTP hop, bind `tenantId`/`actorId`/`roles` from OIDC claims while letting session `environmentId` switches (`POST /api/context/environment`) persist across requests, reject `/context/actor` spoofing (`403 OIDC_MANAGED_IDENTITY`), and handle topbar **Sign Out** (`AppShell.tsx`) via CSRF-protected `POST /logout` (`X-XSRF-TOKEN`) + `OidcRpLogoutSuccessHandler` forwarding `id_token_hint`, `client_id`, and `post_logout_redirect_uri` through Keycloak `end_session_endpoint` to the matching UACRF-branded `/logged-out` screen (verified in [`EdgeOidcSecurityTest.java`](../../services/edge-gateway/src/test/java/io/uacrf/edge/portal/EdgeOidcSecurityTest.java)). Always verify the live **Sign In -> Authenticated Session -> Sign Out -> `/logged-out` -> Fresh Login Prompt** roundtrip in OIDC-enabled staging/OCI environments, since local dev sandboxes run with `oidc-enabled=false`.
2. **Realm Roles & Authoritative JWT Claims:** `infra/keycloak/uacrf-realm.json` defines 5 RBAC realm roles (`uacrf_viewer`, `uacrf_responder`, `uacrf_service_owner`, `uacrf_tenant_admin`, `uacrf_platform_auditor`), PKCE (`S256`), brute-force + TOTP policy, and `tenant_id`/`tenant`/`environment_id`/`uacrf_actor_id`/`roles` protocol mappers, while `EdgeProxyController` authoritatively derives `X-UACRF-Actor-Id` and `X-UACRF-Tenant-Id` from verified `JwtAuthenticationToken` claims.
3. **Target Cluster Cutover & Priority 1 Secret Rotation Tasks:** Supply production Keycloak client credentials via Kubernetes Secret `uacrf-oidc-secrets` (`--set oauth2.oidcIssuerUri=https://<corporate-oidc-host>/realms/uacrf`, `oauth2.jwtEnabled=true`, `oauth2.uxOidcEnabled=true`), set `UACRF_REQUIRE_PERSISTENT_SIGNING_KEY=true` alongside KMS/sealed JWK keys across `S01`/`S07`/`S10`/`S14`, rotate `keycloak/uacrf-realm.json` dev client secrets (`uacrf-ux-dev-secret`, `uacrf-service-dev-secret`) and database/MinIO `UACRF_EVIDENCE_S3_*` credentials, rotate `UACRF_BILLING_CONFIG_KEY`, set `UACRF_SYNTHETIC_PROBE_URL` on `S11` if using external HTTP journey validation, flush/isolate `V1` sample tenant (`11111111-...`) data in fresh production databases, federate corporate Okta/Entra/Google IdP brokers, and on `uacrf-website` rotate `UACRF_SESSION_SECRET` / `UACRF_OPS_PASSWORD` and configure tenant-scoped `UACRF_S14_TENANT_ID`/`UACRF_S14_ENVIRONMENT_ID` (required in production or S14 promotion pauses with `S14_SCOPE_UNCONFIGURED`; `/track` `"demo-pin-1042"` prefill has already been removed, optionally gate `/ops` behind OIDC).

### 3.2 Execute Distributed Load & Latency Certification (`NFR-PRF-001`, `NFR-PRF-002`)
1. **Cluster-Scale `k6` Run (`infra/perf/uacrf-load-smoke.js`):**
   Scale `--vus` and `--duration` cleanly against the deployed staging/production cluster ingress (`EDGE01` + `UX01`) to verify `p95 <= 2000ms` interactive response (`NFR-PRF-002`) and `p95 <= 10s` telemetry evaluation (`NFR-PRF-001`) with `< 1%` failures:
   ```bash
   k6 run --vus 50 --duration 10m \
     -e UACRF_EDGE_URL=https://<edge-ingress> \
     -e UACRF_UX_URL=https://<ux-ingress> \
     infra/perf/uacrf-load-smoke.js
   ```
2. **Baseline Single-Host Gate (`infra/perf/run-local-perf-gate.mjs`):**
   Retain for CI/pre-release regression smoke checks.

### 3.3 Schedule & Certify Continuity Drills (`NFR-RPO-001`, `NFR-GPH-004`, `NFR-AVL-001`)
1. **WAL & Base Backups (`infra/scripts/backup-and-pitr.sh`):**
   Run on a recurring schedule (`<= 15m` RPO target) shipping SHA-256 checksummed PostgreSQL PITR base/WAL backups + Neo4j graph dumps to the sovereign WORM bucket from Phase 1.
2. **Automated Isolated Clean-Database Restore Verification (`infra/scripts/verify-pitr-restore.sh`):**
   Schedule weekly/monthly drills against all 4 PostgreSQL databases (`uacrf_core` [hosting `foundation`, `catalog`, `evidence`, `graph`, `objectives`, `assessment`, `policy`, `knowledge`, `reporting` schemas], `uacrf_discovery`, `uacrf_recovery`, and `uacrf_advisory`) verifying `rtoElapsedSeconds <= 14400` (`4h`):
   ```bash
   SOURCE_DB=uacrf_core ./infra/scripts/verify-pitr-restore.sh ./artifacts/pitr-drills
   ```
3. **Graph Post-Restore Reconciliation (`NFR-GPH-004`):** After any Neo4j restore, verify `S06 GraphDriftReconciler` reaches synchronized status before permitting consequential recovery workflows.
4. **Availability SLI Sign-Off (`NFR-AVL-001`):** Collect `30`–`90` days of live Prometheus uptime metrics (`up`, HTTP 5xx error budget, PDB eviction logs) demonstrating `>= 99.9%` monthly control-plane availability.

---

## Phase 4: Controlled Cutover to Live Cloud Recovery (`S10` / `S11`)

Live cloud mutation (`AWS`, `GCP`, `Azure`, `OCI`, `Kubernetes`) is double-gated so accidental writes cannot happen from telemetry credentials alone.

1. **Provision Separate Least-Privilege Action Identities (`NFR-SEC-003`):**
   Create dedicated execution accounts/roles scoped **only** to allowlisted non-critical sandbox/staging targets first, separate from `S03` discovery identities (`AwsLiveRecoveryGateway`, `GcpLiveRecoveryGateway`, `AzureLiveRecoveryGateway`, `OciLiveRecoveryGateway`).

2. **Configure `S11` Recovery Environment Variables (`services/recovery-service/src/main/resources/application.yml`):**
   - **Master switch:** `UACRF_RECOVERY_LIVE_ENABLED=true`
   - **GCP:** `UACRF_RECOVERY_GCP_ENABLED=true`, `UACRF_RECOVERY_GCP_PROJECT`, `UACRF_RECOVERY_GCP_REGION`, `UACRF_RECOVERY_GCP_ZONE`, `UACRF_RECOVERY_GCP_CREDENTIALS_FILE`
   - **AWS:** `UACRF_RECOVERY_AWS_ENABLED=true`, `UACRF_RECOVERY_AWS_REGION`, `UACRF_RECOVERY_AWS_ECS_CLUSTER`, dedicated `UACRF_RECOVERY_AWS_*` credentials
   - **Azure:** `UACRF_RECOVERY_AZURE_ENABLED=true`, `UACRF_RECOVERY_AZURE_SUB`, `UACRF_RECOVERY_AZURE_RG`, dedicated `UACRF_RECOVERY_AZURE_*` credentials
   - **OCI:** `UACRF_RECOVERY_OCI_ENABLED=true`, `UACRF_RECOVERY_OCI_REGION`, `UACRF_RECOVERY_OCI_TENANCY`, `UACRF_RECOVERY_OCI_LB_OCID`, dedicated `UACRF_RECOVERY_OCI_*` credentials
   - **Kubernetes:** `UACRF_RECOVERY_K8S_ENABLED=true`, `UACRF_RECOVERY_K8S_API_URL`, `UACRF_RECOVERY_K8S_NAMESPACE`, service account token

3. **Enable Per-Tenant Live Mode Explicitly:**
   Even when `UACRF_RECOVERY_LIVE_ENABLED=true` is set, execution stays simulated until explicitly activated per tenant via `POST /v1/recovery/live-mode` (verified alongside `GET /v1/recovery/kill-switch`).

4. **Execute Staging Game-Day Scenarios (`F01–F14`):**
   - Run `F01` (compute scale/restart), `F02` (zone impairment), `F05` (canary rollback), `F07` (permission denial -> safe `UNKNOWN`), `F08` (telemetry loss -> policy block), `F12` (approval expiry / break-glass audit), `F13` (multi-region failover), and `F14` (backup restore) in customer pre-production.
   - Confirm `P3` single-use authorization enforcement (`SELF_APPROVAL_FORBIDDEN`, `TARGET_SUBSTITUTION_FORBIDDEN`) and automatic `Temporal` saga `compensate()` rollback on synthetic `P6` validation failure before enabling any production tenant live mode.

---

## Phase 5: Organizational Onboarding & External `Phase E4` Certifications

The remaining non-software work (`NFR-OPS-002`, external `Phase E4` audits) requires corporate governance execution using UACRF's generated compliance artifacts:

1. **Staff Accountable Owners, Application & Advisory Personas (`NFR-OPS-002`):**
   - Appoint named corporate employees to every role in [`OPERATIONAL_OWNERSHIP_CHARTER.md`](../compliance/OPERATIONAL_OWNERSHIP_CHARTER.md) (`Product Owner`, `Engineering Owner`, `Operational / SRE Owner`, `Security Owner`, `Customer Support Lead`, `Documentation & Compliance Lead`).
   - Clear both **Customer Application Personas** (*Platform/SRE Operator*, *2nd-Person Security Approver*, *AI Safety/MLOps Lead*, *Product BIA Owner*, *GRC Auditor*) and **Assessment & Advisory Personas** (*Engagement Lead*, *Principal Solutions Architect*, *Cloud/IAM Delivery Engineer*, *AI Resilience Advisor*) across `raci_owner`..`raci_approval` in `/settings/admin-suite`.
   - Establish staffed 24x7 P0/P1 on-call rotation (15-min P0 security/SRE escalation SLA) and funded operational support budget.

2. **Integrate Enterprise Commercial & Billing Systems (`FR-PRD-*`):**
   - Configure scheduled retrieval from `GET /v1/reporting/erp-export?tenantId=...&environmentId=...&format=csv` (or `format=json`) into corporate ERP/GL billing workflows.
   - Onboard active customer engagements and 6-role RACI accountability checklists in `/settings/admin-suite`.

3. **Complete Accessibility Human Assistive Audit (`NFR-ACC-001`):**
   - Complement automated Playwright + `@axe-core/playwright` (`42/42` passing in `infra/e2e`, covering all `29` static portal routes + `13` E2E/persona flows) with manual **NVDA** (Windows) and **JAWS / VoiceOver** screen-reader walkthroughs across all `32` registered routes (`27` views), documenting sign-off in the compliance dossier.

4. **Generate External Auditor Packages (`S14`, `OSCAL`, `SOC 2`):**
   - Export OSCAL 1.1.2 System Security Plan JSON via `GET /v1/reporting/oscal-ssp` (or `/settings/admin-suite/oscal-ssp` in `UX01`).
   - Run `bash infra/scripts/collect-soc2-evidence.sh` after each production release / quarterly audit checkpoint to bundle signed SHA-256 manifests (`MANIFEST.sha256`), `policies/baseline.rego`, `contracts/neo4j/ontology_catalog.json`, `contracts/traceability/requirements_traceability.json`, PITR script & receipts, and JUnit XML results.
   - Issue time-bound, watermarked external auditor portals under `/assurance` (`POST /v1/assurance-rooms`).

### 5.1 Accredited `Phase E4` Audit Checklist

| Mandate Coverage | Primary Technical Inputs From UACRF | Required Organizational / Assessor Action |
|---|---|---|
| **NIST SSDF / SLSA (`REG-SSDF`)** | CodeQL, Gitleaks, Trivy, CycloneDX SBOM, Cosign CI gates | Enforce branch protection reviews & hardware signing keys on `main` |
| **FIPS 140-3 & FedRAMP (`REG-FEDRAMP`)** | OSCAL 1.1.2 SSP export, `FipsCryptoProfile`, RLS/mTLS Helm | Validate cloud HSM/CMK FIPS certificates & engage accredited **3PAO** for RAR/sponsorship |
| **SOC 2 Type I & Type II (`REG-SOC2`)** | `collect-soc2-evidence.sh` manifests + `S14` Assurance Rooms | CPA Type I readiness check followed by `3`–`12` month Type II observation window |
| **ISO/IEC 27001 / 22301 / 42001** | WORM Object Lock digests, 9-domain proofs, AI safeguards | Formal ISMS/BCMS/AIMS policies, management review, internal audit & registrar Stage 1/2 |
| **PCI DSS v4.0 (`REG-PCI`)** | Pre-storage PAN redaction, CDE isolation, WORM audit trail | Scoped **QSA** CDE boundary assessment & Attestation of Compliance (AOC) |
| **HIPAA / HITECH (`REG-HIPAA`)** | Pre-storage PHI redaction, Healthcare sector profile | Execute Business Associate Agreements (**BAA**) & optional HITRUST CSF review |
| **EU DORA / NIS2 & UK PRA / FCA** | ICT dependency registers, scenario tests, P5 independence dossiers | Board impact-tolerance sign-off & supervisory submission |
| **GDPR / ISO 27701 & EU AI Act** | Pre-storage PII redaction, Critic dissent logs, Model Cards | Legal counsel DPA/ROPA sign-off & AI conformity assessment dossier |

---

## Next Horizon: Post-Launch Commercial Expansion Roadmap (`RTM Bucket 6`)

Phases 1–5 above complete production customer rollout with today's implemented codebase. Beyond initial go-live, the focused high-leverage product additions tracked in [Requirements Traceability Matrix Bucket 6](../traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md#7-consolidated-pending-work-register-plain-english-checklist) expand UACRF's multi-cloud governance moat without overlapping raw log/APM stores:

1. **Signal & AI-SRE Importers (`S03`/`S05`):** Native Datadog, Prometheus/PromQL, Grafana, New Relic, and Dynatrace SLI importers plus **Traversal / AI-SRE & PagerDuty webhook ingestion** feeding existing metrics and triage alerts straight into zero-assumption UACRF governance.
2. **Shift-Left IaC Plan Parser (`uacrf-ci-gate` v2):** Parse native `tfplan.json`, CloudFormation, and Bicep topology diffs against Neo4j `P5` correlation domains with automated GitHub/GitLab PR check-run blockers pre-merge.
3. **Cloud AI Agent Control-Plane Discovery (`S02`/`S03`):** Native asset rules (`AWS Bedrock Agent`, `GCP Vertex ReasoningEngine`, `Azure AI Foundry`, `OCI GenAI`) and 1-click promotion into `/agents`.
4. **Runbook Studio, 90-Day Executive Trends & Shadow Graph ML (`S11`/`S14`/`MLT01`):** Visual runbook composer with `runbookCertified` expiry + recurring nonprod Game Days, 90-day MTTR/SPOF Board PDF briefs, and strictly non-authoritative Neo4j `UNCERTAIN` link prediction + GNN outage forecasting.
