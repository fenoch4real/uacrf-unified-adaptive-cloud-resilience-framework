# UACRF Local & Multi-Cloud Enterprise Deployment Infrastructure (`GCP`, `AWS`, `Azure`, `OCI`)

> **Sections:** [1. SSDF Pipeline](#1-ssdf--slsa-devsecops-promotion--supply-chain-integrity-pipeline) · [2. Zero-Trust Topology](#2-zero-trust-four-cloud-network-identity--infrastructure-topology) · [3. Control Mapping](#3-compliance--resilience-controls-mapped-to-cloud-infrastructure) · [4. Provider Onboarding](#4-multi-cloud-sandbox-connection--onboarding-guide-gcp-aws-azure-oci-otel) ([GCP](#41-google-cloud-platform-gcp--gui-console--cli-setup-verified-live) · [AWS](#42-amazon-web-services-aws--gui-console--cli-sigv4-setup-verified-live-for-s03) · [Azure](#43-microsoft-azure--gui-console--cli-entra-setup-verified-live-for-s03) · [OCI](#44-oracle-cloud-infrastructure-oci--gui-console--cli-api-key-setup-verified-live-for-s03) · [OTel](#45-opentelemetry-collector-otel--local-collector-setup) · [4-Cloud Complex Lab](#46-complex-multi-cloud-resilience-lab-aws--gcp--azure--oci-via-terraform))

---

## 1. SSDF / SLSA DevSecOps Promotion & Supply-Chain Integrity Pipeline

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    Dev["Dev (SAMPLE_LOCAL Fixtures, Zero Prod Secrets)"] -->|PR + Review| CI["CI Build & Testcontainers (PG17 + Neo4j 5.26)"]
    CI --> Scan["SSDF Gates: CodeQL SAST + Gitleaks + Trivy CVE + CycloneDX SBOM"]
    Scan --> Sign["Cosign Image Signing + Digest Pinning"]
    Sign -->|Approved Change Ticket| Preprod["Preproduction Staging (Masked Data + S13 Fault Drills + Playwright E2E)"]
    Preprod -->|Dual-Approval Release Gate| Prod["Production Enterprise Cluster (RLS + KMS/FIPS + mTLS)"]

    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Dev,Preprod triggerStyle;
    class CI,Prod storageStyle;
```

---

## 2. Zero-Trust Four-Cloud Network, Identity & Infrastructure Topology

![UACRF Zero-Trust Network, Identity, OPA & Four-Cloud Topology](../assets/uacrf-zero-trust-deployment.svg)

---

## 3. Compliance & Resilience Controls Mapped to Cloud Infrastructure

- **Separate Read-Only vs. Action Identities Across All 4 Clouds:** Discovery (`S03`) uses zero-write OIDC-federated identities (`GCP Service Account`, `AWS AssumeRole`, `Azure Managed Identity`, `OCI Dynamic Group`), while recovery (`S11`) assumes short-lived execution roles strictly gated by `P3` single-use RS256 JWS tokens and target allowlists.

- **Cross-Cloud Correlation-Domain Mapping (`P5`):** UACRF explicitly inspects whether multi-cloud paths (`AWS`, `GCP`, `Azure`, `OCI`) share underlying failure domains such as federated IdP, global DNS, shared KMS/Vault, or upstream third-party AI APIs.

- **Data Residency & Immutable Retention (`GDPR`, `HIPAA`, `DORA`):** Regional clusters pin PostgreSQL, Neo4j, and native cloud WORM buckets (**AWS S3 Object Lock**, **GCS Bucket Lock**, **Azure Immutable Blob**, **OCI Object Storage Retention Rules**) inside approved jurisdictions (`US`, `EU`).

- **PCI DSS v4.0 / FedRAMP Enclaves:** Cardholder Data Environments and FedRAMP workloads isolate telemetry collectors behind private interconnects (`PrivateLink`, `Cloud Interconnect`, `ExpressRoute`, `OCI Service Gateway`) with PII/PHI/PAN scrubbing prior to leaving the customer boundary.

---

## 4. Multi-Cloud Sandbox Connection & Onboarding Guide (`GCP`, `AWS`, `Azure`, `OCI`, `OTel`)

You do **not** need to install UACRF inside a cloud account to scan that account. Keep UACRF running locally (or in SaaS) and connect `S03` read-only (`NFR-SEC-003` — strictly separated from any `S11` recovery identity). Never commit cloud JSON keys or tokens to Git; store keys outside the repo (for example under `~/.config/`).

> **Guided Environment Switching, Clean UACRF Onboarding & Separate Chaos Sandbox (`:8490`):**
> - Every tenant starts with two canonical environments in the **Topbar Environment Switcher** (`UX01 :8080`): **`Nonproduction Lab`** (`nonproduction`, `STAGING`, `production=false`, `SANDBOX` pill) and **`Production Boundary`** (`production`, `PRODUCTION`, `production=true`, `LIVE` pill). Additional custom environments (`DEV`, `STAGING`, `PRODUCTION`, `REGULATED`) can still be created on demand via **`/setup`** (`Setup & Onboarding` 4-step wizard).
> - **Zero Demo/Test Fixtures in UACRF (`:8080`) — Separate Chaos Sandbox (`:8490`):** UACRF itself contains **only** clean live/sandbox cloud onboarding (**Attach Read-Only Cloud Feed** / **Add connection** for AWS, GCP, Azure, OCI, and OTel, service registration, journey mapping, and P1/P5 path certification) and never embeds demo apps or fault tuners. For non-production evaluation, `/setup` and `/experiments` surface an external **Open Chaos Sandbox (:8490)** link (`UACRF_CHAOS_SANDBOX_URL`, hidden on `production=true`) pre-bound to the active non-production workspace; **Chaos Sandbox (`:8490`)** hosts all 5 sample applications (`northstar`, `aws-retail`, `gcp-boutique`, `azure-store`, `oci-cloud`), Terraform Multi-Cloud Lab presets (`tf-lab-all` 19-node mesh with normalized AI models/agents, `tf-lab-aws`, `tf-lab-gcp`, `tf-lab-azure`, `tf-lab-oci`), the **Custom Terraform & Shared-Fate SPOF Builder** (`AWS`, `GCP`, `Azure`, `OCI`, `Include K8s & DB Stores`, `Shared KMS/IdP/DNS SPOF`, `Initial SLI %`), and multi-layer fault drills that push live changes straight into UACRF `/dependencies`, `/control`, `/assess`, and `/advisory`.
> - **Dual-Gate Sandbox Purge & Configuration-Only Reset:** In local Docker Compose and OCI staging, `UACRF_SANDBOX_FLUSH_ENABLED=true` unlocks the single **`Purge Sandbox`** button on `/setup` (and `:8490` **Purge UACRF Workspace** in Chaos Sandbox) on non-production environments to wipe services, journeys, telemetry, and graph edges for a clean live-cloud setup (strictly blocked whenever `production=true` with `403 PRODUCTION_FLUSH_FORBIDDEN`; production Helm sets `global.sandboxFlushEnabled: false`). To wipe all runtime/test tables across Postgres + Neo4j while keeping configuration tables (`foundation.*`, `sector_template`, `tenant_sector_profile`, billing catalog, ML/live-execution/advisory configs), run [`infra/scripts/reset-clean-config-only.sh`](../../infra/scripts/reset-clean-config-only.sh). Immutable WORM `evidence.object_blob`, `recovery.consumed_nonce`, `foundation.*`, and `catalog.sector_template` are never wiped by API purge.
> - **Complex 4-Cloud Testbed (`AWS` + `GCP` + `Azure` + `OCI` via Terraform):** Deploy the full multi-region topology directly into your own cloud accounts with intentional `KMS_KEY`/`IDP`/`DNS` shared-fate traps via [`infra/terraform/complex-multicloud-lab/README.md`](../../infra/terraform/complex-multicloud-lab/README.md) (`./run-lab.sh check|validate|apply|wire-uacrf|chaos-drift|destroy`), or preview/customize its 19-node topology and SPOFs immediately inside Chaos Sandbox (`:8490`).

### Provider Live-Auth Readiness Matrix

| Provider | Live API Endpoint (`S03`) | Auth Implemented Today | Live Sandbox Status |
|---|---|---|---|
| **GCP** | `cloudasset.googleapis.com/v1` + `monitoring.googleapis.com/v3` + `logging.googleapis.com/v2` | Native `GcpCredentialProvider` (Service Account RS256 JWT + `authorized_user` ADC refresh + explicit bearer token) | **Verified live** (`uacrf-sandbox-123`: Asset Inventory + Cloud Monitoring + Cloud Audit Logs) |
| **AWS** | `resource-explorer-2.<region>.amazonaws.com/Search` + `monitoring.<region>.amazonaws.com` + `logs.<region>.amazonaws.com` | Native `AwsSigV4SignerSupport` + `AwsCredentialProvider` (`AWS4-HMAC-SHA256`, STS `AssumeRole`, `~/.aws/credentials`, `AWS_*` env) | **Verified live** (`us-west-2` aggregator: Resource Explorer 2 + CloudWatch Metrics `ListMetrics`/`GetMetricData` + CloudWatch Logs `DescribeLogGroups`/`FilterLogEvents`) |
| **Azure** | `management.azure.com/providers/Microsoft.ResourceGraph/resources` + `Microsoft.Insights/metrics` + Activity Logs | Native `AzureCredentialProvider` (Entra ID `client_credentials` auto-refresh, `~/.config/azure/uacrf-azure-sandbox.json`, `AZURE_*` env, bearer token) | **Verified live** (Entra ID OAuth2 + Azure Resource Graph + Azure Monitor Metrics & Activity Logs) |
| **OCI** | `query.<region>.oci.oraclecloud.com/20180409/resources` + `telemetry.<region>.oci.oraclecloud.com` + `audit.<region>.oci.oraclecloud.com` | Native `OciRequestSignerSupport` (`Signature version="1"` RSA-SHA256, `~/.oci/config` INI + unencrypted PKCS#8/PKCS#1 PEM, `OCI_*` env, bearer proxy) | **Verified live** (`us-sanjose-1` tenancy: OCI Resource Search + PII-scrubbed IAM/Policy normalization + OCI Audit Events; Monitoring metrics mock-verified) |
| **OTel** | `http://otel-collector:4318` | `OtelReceiverAdapter` + [otel-collector-config.yaml](../../infra/otel/otel-collector-config.yaml) | Local OTLP collector runs debug + `otlphttp/uacrf` exporter (`POST http://control-core:8082/v1/telemetry/otel` for live traces, metrics, and logs) |

---

### 4.1 Google Cloud Platform (GCP) — GUI Console & CLI Setup (`Verified Live`)

#### Option A: Google Cloud Console Web GUI

1. **Create/Select Sandbox Project:** Open [Google Cloud Console](https://console.cloud.google.com/) and create or pick a sandbox project (note its **Project ID**, e.g. `uacrf-sandbox-123`).

2. **Enable Discovery APIs:** Go to **APIs & Services -> Library** and enable:
   - `Cloud Asset API` (`cloudasset.googleapis.com`)
   - `Cloud Monitoring API` (`monitoring.googleapis.com`)
   - `Cloud Logging API` (`logging.googleapis.com`)
   - `Cloud Resource Manager API` (`cloudresourcemanager.googleapis.com`)

3. **Create Read-Only Service Account (`uacrf-discovery-ro`):** Go to **IAM & Admin -> Service Accounts -> + Create Service Account** and grant only read-only roles:
   - `Cloud Asset Viewer` (`roles/cloudasset.viewer`)
   - `Monitoring Viewer` (`roles/monitoring.viewer`)
   - `Logs Viewer` (`roles/logging.viewer`) *(if adding later, wait ~30–60s for IAM propagation)*
   - `Browser` (`roles/browser`)

4. **Download Sandbox JSON Key:** Open `uacrf-discovery-ro` -> **Keys -> Add Key -> Create new key -> JSON** and save outside the repo (e.g. `~/.config/gcloud/uacrf-gcp-sandbox.json`).

5. **Create Sample Resource(s):** In **Cloud Storage -> Buckets** or **Pub/Sub -> Topics**, create one tiny test resource so Cloud Asset Inventory returns real assets.

#### Option B: CLI / Docker `gcloud` or Terraform
- Automated script (uses host `gcloud` or Dockerized `google-cloud-cli`):
  ```bash
  docker run --rm -it -v "$HOME/.config/gcloud:/root/.config/gcloud" \
    gcr.io/google.com/cloudsdktool/google-cloud-cli:slim \
    gcloud auth application-default login
  ./infra/scripts/setup-gcp-sandbox.sh <YOUR_GCP_PROJECT_ID> --create-sample-bucket
  ```
- Or Terraform: [infra/terraform/gcp-sandbox-discovery/main.tf](../../infra/terraform/gcp-sandbox-discovery/main.tf)

#### Connect & Run UACRF `S03`
```bash
export UACRF_DISCOVERY_GCP_ENABLED=true
export UACRF_DISCOVERY_GCP_PROJECT=<YOUR_GCP_PROJECT_ID>
export GOOGLE_APPLICATION_CREDENTIALS="$HOME/.config/gcloud/uacrf-gcp-sandbox.json"
```
Trigger live scans via the portal (`/settings/connections` -> **Poll Live Cloud Inventory & Telemetry**) or directly via API:
- Asset Inventory (`POST /v1/inventory/poll`):
  ```json
  {"tenantId":"11111111-1111-7111-8111-111111111111","environmentId":"22222222-2222-7222-8222-222222222222","provider":"GCP","scopeFilter":"*"}
  ```
- Cloud Monitoring v3 + Cloud Logging v2 (`POST /v1/telemetry/poll/gcp`):
  ```json
  {"tenantId":"11111111-1111-7111-8111-111111111111","environmentId":"22222222-2222-7222-8222-222222222222","includeMetrics":true,"includeLogs":true,"windowMinutes":60,"persist":true}
  ```

#### Optional: Toggle-Gated Live GCP Recovery (`S11`, Disabled by Default — Live Execution Deferred)
By default, `S11 recovery-service` executes in safe `DRY_RUN_SIMULATED` mode (`uacrf.recovery.live-execution.enabled=false` and tenant UI toggle `/recover` = `OFF`). `GcpLiveRecoveryGateway` is currently verified in `DRY_RUN_SIMULATED` and `MockRestServiceServer` tests only; provisioning separate execution service accounts and testing live Cloud Run/MIG mutations on GCP is deferred for later. To enable real Cloud Run revision traffic splits or Compute MIG resizes on a non-prod sandbox, **all three** must be enabled:
1. Create a **separate** least-privilege GCP execution service account (e.g. `roles/run.developer` or `roles/compute.instanceAdmin.v1`) — never reuse `uacrf-discovery-ro` (`NFR-SEC-003`).
2. Start `recovery-service` with:
   ```bash
   export UACRF_RECOVERY_LIVE_ENABLED=true
   export UACRF_RECOVERY_GCP_ENABLED=true
   export UACRF_RECOVERY_GCP_PROJECT=<YOUR_GCP_PROJECT_ID>
   export UACRF_RECOVERY_GCP_CREDENTIALS_FILE="$HOME/.config/gcloud/uacrf-gcp-exec.json"
   ```
3. Flip the tenant live-mode toggle ON in UX01 (`/recover`) or via `POST /v1/recovery/live-mode`.

#### Optional: Live Vertex AI Advisory Synthesis (`S09`, `DETERMINISTIC` by Default)
By default, `S09 advisory-service` runs with `uacrf.advisory.llm.enabled=false` (`DETERMINISTIC_GROUNDED`) so advisory drafts require zero external LLM keys. To enable live **Google Vertex AI (Gemini)** synthesis using GCP Service Account JSON or ADC credentials:
1. Enable `Vertex AI API` (`aiplatform.googleapis.com`) in your sandbox project and grant `roles/aiplatform.user` to your Vertex service account (or ADC user).
2. Start `advisory-service` with:
   ```bash
   export UACRF_LLM_ENABLED=true
   export UACRF_LLM_PROVIDER=GOOGLE_VERTEX
   export UACRF_GCP_VERTEX_PROJECT=<YOUR_GCP_PROJECT_ID>
   export UACRF_GCP_VERTEX_LOCATION=us-central1
   export UACRF_GCP_VERTEX_MODEL=gemini-2.0-flash
   export UACRF_LLM_GOOGLE_CREDENTIALS_FILE="$HOME/.config/gcloud/uacrf-vertex.json" # optional; falls back to GOOGLE_APPLICATION_CREDENTIALS or gcloud ADC
   ```
3. Run bounded analysis in UX01 (`/advisory` -> **Synthesize advisory draft**) or `POST /v1/advisory/runs`. PII scrubbing, SSRF metadata blocks, token budgets, prompt-injection filters, and Critic dissent preservation (`BLOCKING_CONCERN` / `UNRESOLVED`) remain enforced; if Vertex AI is unreachable, synthesis safely falls back to `GOOGLE_VERTEX_FALLBACK`.

---

### 4.2 Amazon Web Services (AWS) — GUI Console & CLI SigV4 Setup (`Verified Live` for `S03`)

#### Option A: AWS Console Web GUI (Recommended for First Local Test)

1. **Enable AWS Resource Explorer Aggregator:** Open **AWS Console -> AWS Resource Explorer** in your target region (e.g., `us-west-2` or `us-east-1`), choose **Turn on Resource Explorer -> Quick setup** to create an **Aggregator index** and default view, and allow 1–2 minutes for indexing.

2. **Create Read-Only IAM Identity (`uacrf-discovery-ro`):**
   - Open **IAM -> Users -> Create user** (for direct `~/.aws/credentials` testing) or **IAM -> Roles** (for cross-account STS `AssumeRole`), named `uacrf-discovery-ro`.
   - Attach strictly read-only AWS managed policies (`AWSResourceExplorerReadOnlyAccess`, `CloudWatchReadOnlyAccess`, `CloudWatchLogsReadOnlyAccess`, optional `ViewOnlyAccess` — never write permissions per `NFR-SEC-003`).

3. **Save Credentials Outside the Repo (`~/.aws/credentials`):**
   - Create an access key in **IAM -> Users -> `uacrf-discovery-ro` -> Security credentials**, store it in a regular INI **file** (`chmod 600 ~/.aws/credentials`):
     ```ini
     [uacrf-ro]
     aws_access_key_id = <YOUR_READONLY_ACCESS_KEY_ID>
     aws_secret_access_key = <YOUR_READONLY_SECRET_ACCESS_KEY>
     region = us-west-2
     ```
   - Verify with `AWS_PROFILE=uacrf-ro aws sts get-caller-identity`.

4. **Optional Sample Sandbox Resource:** Create a tiny S3 bucket (`uacrf-sandbox-assets-...`) or SQS queue so inventory & CloudWatch metrics show workloads immediately.

#### Option B: CLI / Docker `aws-cli` or Terraform (STS `AssumeRole` Pattern)
- Automated script (provisions the `uacrf-discovery-ro` IAM Role + Resource Explorer aggregator index):
  ```bash
  ./infra/scripts/setup-aws-sandbox.sh us-west-2
  ```
- Or Terraform: [infra/terraform/aws-sandbox-discovery/main.tf](../../infra/terraform/aws-sandbox-discovery/main.tf)

#### Connect & Run UACRF `S03` (Native SigV4)
- **Using local `~/.aws/credentials` IAM user profile (`uacrf-ro`):**
  ```bash
  export UACRF_DISCOVERY_AWS_ENABLED=true
  export UACRF_DISCOVERY_AWS_REGION=us-west-2
  export UACRF_DISCOVERY_AWS_PROFILE=uacrf-ro
  # Or pass UACRF_DISCOVERY_AWS_CREDENTIALS_FILE="$HOME/.aws/credentials" explicitly
  ```
- **Or using STS `AssumeRole` (if using `setup-aws-sandbox.sh` / Terraform IAM Role):**
  ```bash
  export UACRF_DISCOVERY_AWS_ENABLED=true
  export UACRF_DISCOVERY_AWS_REGION=us-west-2
  export UACRF_DISCOVERY_AWS_ROLE_ARN=arn:aws:iam::<ACCOUNT_ID>:role/uacrf-discovery-ro
  export UACRF_DISCOVERY_AWS_EXTERNAL_ID=uacrf-sandbox
  ```
Trigger live scans in UX01 (`/settings/connections` -> pick `AWS` and click **Poll Live Cloud Inventory & Telemetry**) or directly via API:
- Resource Explorer 2 (`POST /v1/inventory/poll` with `{"tenantId":"...","environmentId":"...","provider":"AWS","scopeFilter":"*"}`).
- CloudWatch Metrics (`ListMetrics` + `GetMetricData`) + CloudWatch Logs (`DescribeLogGroups` -> `FilterLogEvents`) via `POST /v1/telemetry/poll/aws` with `{"tenantId":"...","environmentId":"...","region":"us-west-2","includeMetrics":true,"includeLogs":true,"windowMinutes":60,"persist":true}` (omit `logGroupName` to auto-discover active log groups).

#### Optional: Toggle-Gated Live AWS Recovery (`S11`, Disabled by Default — Live Execution Deferred)
By default, `S11 recovery-service` stays in `DRY_RUN_SIMULATED`. `AwsLiveRecoveryGateway` is currently verified in `DRY_RUN_SIMULATED` and `MockRestServiceServer` tests only; provisioning separate `S11` execution IAM credentials, STS `AssumeRole` support in `S11`, and testing live ECS/ASG mutations on AWS is deferred for later. To allow bounded `AWS_ECS_ROLLBACK` or `AWS_ASG_SCALE` mutations against a non-prod sandbox (`AwsLiveRecoveryGateway`):
```bash
export UACRF_RECOVERY_LIVE_ENABLED=true
export UACRF_RECOVERY_AWS_ENABLED=true
export UACRF_RECOVERY_AWS_REGION=us-east-1
export UACRF_RECOVERY_AWS_ECS_CLUSTER=sandbox-cluster
export UACRF_RECOVERY_AWS_ACCESS_KEY_ID=<SEPARATE_EXECUTION_KEY_ID>
export UACRF_RECOVERY_AWS_SECRET_ACCESS_KEY=<SEPARATE_EXECUTION_SECRET>
```
Then flip the tenant live-mode toggle ON in UX01 (`/recover`) or via `POST /v1/recovery/live-mode`.

---

### 4.3 Microsoft Azure — GUI Console & CLI Entra Setup (`Verified Live` for `S03`)

#### Option A: Azure Portal GUI Steps

1. **Register Resource Providers & Pick Subscription:** In **Azure Portal -> Subscriptions**, copy your **Subscription ID**, open **Settings -> Resource providers**, and register `Microsoft.ResourceGraph` and `Microsoft.Insights`.

2. **Create Read-Only Service Principal (`uacrf-discovery-ro`):** Go to **Microsoft Entra ID -> App registrations -> + New registration**, copy the **Application (client) ID** and **Directory (tenant) ID**, create a **Client secret**, and save outside the repo (`~/.config/azure/uacrf-azure-sandbox.json`, `chmod 600`).

3. **Assign Read-Only RBAC Roles:** In **Subscriptions -> Access control (IAM) -> + Add role assignment**, grant ONLY `Reader` and `Monitoring Reader`.

4. **Optional Sample Sandbox Resource:** Create a tiny resource group (`uacrf-sandbox-rg`) and Standard LRS Storage Account or Virtual Network so Resource Graph & Monitor return live resources.

#### Option B: CLI / Docker `az` or Terraform
- Automated script (uses host `az` or Dockerized `mcr.microsoft.com/azure-cli`):
  ```bash
  az login
  ./infra/scripts/setup-azure-sandbox.sh <YOUR_SUBSCRIPTION_ID> --create-sample-storage
  ```
- Or Terraform: [infra/terraform/azure-sandbox-discovery/main.tf](../../infra/terraform/azure-sandbox-discovery/main.tf)

#### Connect & Run UACRF `S03` (Entra OAuth2 Auto-Refresh or Bearer Token)
- **Using Service Principal OAuth2 auto-refresh (recommended):**
  ```bash
  export UACRF_DISCOVERY_AZURE_ENABLED=true
  export UACRF_DISCOVERY_AZURE_SUB=<SUBSCRIPTION_ID>
  export UACRF_DISCOVERY_AZURE_CREDENTIALS_FILE="$HOME/.config/azure/uacrf-azure-sandbox.json"
  # Or pass UACRF_DISCOVERY_AZURE_TENANT_ID / CLIENT_ID / CLIENT_SECRET (or AZURE_TENANT_ID / AZURE_CLIENT_ID / AZURE_CLIENT_SECRET)
  ```
- **Or using a short-lived `az` CLI bearer token:**
  ```bash
  export UACRF_DISCOVERY_AZURE_ENABLED=true
  export UACRF_DISCOVERY_AZURE_SUB=<SUBSCRIPTION_ID>
  export UACRF_DISCOVERY_AZURE_TOKEN="$(az account get-access-token --resource https://management.azure.com/ --query accessToken -o tsv)"
  ```
Trigger scans in UX01 (`/settings/connections` -> pick `AZURE` and click **Poll Live Cloud Inventory & Telemetry**) or directly via API:
- Azure Resource Graph (`POST /v1/inventory/poll` with `{"tenantId":"...","environmentId":"...","provider":"AZURE","scopeFilter":"*"}`).
- Azure Monitor Metrics + Activity Logs (`POST /v1/telemetry/poll/azure` with `{"tenantId":"...","environmentId":"...","subscriptionId":"<SUBSCRIPTION_ID>","includeMetrics":true,"includeLogs":true,"windowMinutes":60,"persist":true}`).

#### Optional: Toggle-Gated Live Azure Recovery (`S11`, Disabled by Default — Live Execution Deferred)
By default, `S11 recovery-service` stays in `DRY_RUN_SIMULATED`. `AzureLiveRecoveryGateway` (`AZURE_VMSS_REIMAGE` / `AZURE_TRAFFIC_DRAIN`) is currently verified in `DRY_RUN_SIMULATED` and `MockRestServiceServer` tests only; provisioning separate `S11` Azure execution RBAC roles (`Virtual Machine Contributor` / `Traffic Manager Contributor` per `NFR-SEC-003`) and running live mutations against Azure targets is deferred for later. When enabling against a non-prod sandbox:
```bash
export UACRF_RECOVERY_LIVE_ENABLED=true
export UACRF_RECOVERY_AZURE_ENABLED=true
export UACRF_RECOVERY_AZURE_SUB=<SUBSCRIPTION_ID>
export UACRF_RECOVERY_AZURE_RG=uacrf-sandbox-rg
export UACRF_RECOVERY_AZURE_CREDENTIALS_FILE="$HOME/.config/azure/uacrf-azure-exec.json"
```
Then flip the tenant live-mode toggle ON in UX01 (`/recover`) or via `POST /v1/recovery/live-mode`.

---

### 4.4 Oracle Cloud Infrastructure (OCI) — GUI Console & CLI API-Key Setup (`Verified Live` for `S03`)

> **Why OCI takes a few extra steps:** Newer OCI tenancies use **OCI Identity Domains**, so **Users** and **Groups** are nested inside **Domains -> Default domain** (only **Dynamic Groups** appear at the top level of *Identity & Security*), and local UACRF polling uses an asymmetric RSA API signing key stored in a plain-text `~/.oci/config` file rather than a single JSON download.

#### Option A: OCI Console Web GUI (Step-by-Step)

1. **Collect Tenancy OCID, Compartment OCID & Home Region:**
   - Open **OCI Console -> Governance & Administration -> Tenancy details**. Copy your **Tenancy OCID** (`ocid1.tenancy.oc1..aaaa...`) and note your **Home Region identifier** (e.g., `us-ashburn-1`, `us-phoenix-1`, `us-sanjose-1`).
   - Open **Identity & Security -> Compartments** to copy your sandbox **Compartment OCID** (or use the root Tenancy OCID to scan the whole tenancy).

2. **Create BOTH a Read-Only Group AND a Dedicated Service User (`uacrf-discovery-ro`):**
   - Policy statements target a **Group**, while API signing keys live on a **User** inside that Group (never generate keys on your Tenancy Admin account).
   - **If you only see Dynamic Groups under *Identity & Security*:** Open **Identity & Security -> Domains -> Default domain** (on older non-domain tenancies, *Groups* and *Users* appear directly under *Identity & Security*):
     1. Go to **Groups -> Create group**: enter name `uacrf-discovery-ro` and click **Create**.
     2. Go to **Users -> Create user**: enter `uacrf-discovery-ro` for First/Last/Username (provide a service email if required), assign it to the `uacrf-discovery-ro` group, and click **Create**.
   - *(Dynamic Groups are only needed later if deploying UACRF inside OCI Compute/OKE using Instance Principals—skip them for local API-key polling.)*

3. **Create the Read-Only IAM Policy at the Root Compartment:**
   - Go to **Identity & Security -> Policies**, verify the left-hand Compartment filter is set to your **root compartment** (required for `in tenancy` rules), and click **Create Policy**.
   - Set **Name:** `uacrf-discovery-ro-policy`, click **Show manual editor**, and paste these three read-only statements (never attach `use` or `manage` permissions per `NFR-SEC-003`):
     ```text
     Allow group uacrf-discovery-ro to inspect all-resources in tenancy
     Allow group uacrf-discovery-ro to read metrics in tenancy
     Allow group uacrf-discovery-ro to read audit-events in tenancy
     ```
   - *(Note: If your group lives in a non-default Identity Domain, qualify it as `Allow group '<DomainName>'/'uacrf-discovery-ro' to ...`.)*

4. **Generate the API Signing Key & Save Plain-Text `~/.oci/config` Outside the Repo:**
   - Open **Identity & Security -> Domains -> Default domain -> Users -> `uacrf-discovery-ro`** -> **API keys** -> **Add API key** -> **Generate API key pair**:
     1. Click **Download private key** (`.pem`) and move it into `~/.oci/` with `chmod 600`:
        ```bash
        mkdir -p ~/.oci
        mv ~/Downloads/*.pem ~/.oci/uacrf_ro_api_key.pem
        chmod 600 ~/.oci/uacrf_ro_api_key.pem
        ```
     2. Click **Add** inside the modal (closing before clicking **Add** discards the public key registration).
     3. From **Configuration File Preview**, save a **plain-text** file named **exactly `~/.oci/config`** (avoid macOS TextEdit `.rtf` files):
        ```bash
        cat <<'EOF' > ~/.oci/config
        [DEFAULT]
        user=ocid1.user.oc1..aaaa...
        fingerprint=aa:bb:cc:dd:...
        tenancy=ocid1.tenancy.oc1..aaaa...
        region=us-sanjose-1
        key_file=~/.oci/uacrf_ro_api_key.pem
        EOF
        chmod 600 ~/.oci/config
        ```
   - **Key format note:** UACRF's `OciRequestSignerSupport` accepts unencrypted **PKCS#8** and **PKCS#1** RSA `.pem` keys and automatically strips trailing `OCI_API_KEY` lines.

5. **Optional Sample Sandbox Resource (for Monitoring Metrics):**
   - Even on an empty tenancy, Resource Search and Audit immediately return IAM/Policy inventory and Identity Control Plane audit events (`logs > 0`, `metrics = 0`). Create one tiny Object Storage bucket (`uacrf-sandbox-assets`) or Compute/VCN resource in your `region` to see live Monitoring metrics too.

#### Common OCI Setup Troubleshooting
- **"No Group option under Identity & Security":** Your tenancy uses OCI Identity Domains — look inside **Identity & Security -> Domains -> Default domain -> Groups** (and **Users**).
- **`401 NotAuthenticated` / signature mismatch:** Confirm you clicked **Add** after downloading the `.pem`, check that `fingerprint` in `~/.oci/config` matches the fingerprint listed under the user's **API keys**, and verify `key_file` points to the exact `.pem` downloaded for that key pair.
- **`404 NotAuthorizedOrNotFound` or empty resource list:** Confirm `uacrf-discovery-ro-policy` was created in the **root compartment** (not a child compartment), that `uacrf-discovery-ro` user is actually a member of group `uacrf-discovery-ro`, and that `region` in `~/.oci/config` matches your home/resource region (for example `us-sanjose-1`).
- **`Illegal base64 character` when testing custom tools with OCI `.pem`:** OCI Console downloads append `OCI_API_KEY` after `-----END PRIVATE KEY-----`. UACRF handles this natively; third-party scripts expecting strict PEM may need everything after `-----END PRIVATE KEY-----` trimmed.

#### Option B: CLI / Docker `oci-cli` or Terraform
- Automated script (creates the `uacrf-discovery-ro` IAM group and read-only policy using host `oci` or Dockerized `ghcr.io/oracle/oci-cli`):
  ```bash
  ./infra/scripts/setup-oci-sandbox.sh <TENANCY_OCID> us-ashburn-1 <COMPARTMENT_OCID>
  ```
- Or Terraform: [infra/terraform/oci-sandbox-discovery/main.tf](../../infra/terraform/oci-sandbox-discovery/main.tf)

#### Connect & Run UACRF `S03` (Native OCI Request Signature v1)
```bash
export UACRF_DISCOVERY_OCI_ENABLED=true
export UACRF_DISCOVERY_OCI_REGION=us-ashburn-1
export UACRF_DISCOVERY_OCI_TENANCY=<TENANCY_OCID>
export UACRF_DISCOVERY_OCI_COMPARTMENT=<COMPARTMENT_OCID>
export UACRF_DISCOVERY_OCI_CONFIG_FILE="$HOME/.oci/config"
# Or supply UACRF_DISCOVERY_OCI_USER_OCID, UACRF_DISCOVERY_OCI_FINGERPRINT, and UACRF_DISCOVERY_OCI_KEY_FILE
```
Trigger scans in UX01 (`/settings/connections` -> pick `OCI` and click **Poll Live Cloud Inventory & Telemetry**) or directly via API:
- OCI Resource Search (`POST /v1/inventory/poll` with `{"tenantId":"...","environmentId":"...","provider":"OCI","scopeFilter":"*"}`).
- OCI Monitoring Metrics + Audit Events (`POST /v1/telemetry/poll/oci` with `{"tenantId":"...","environmentId":"...","region":"us-ashburn-1","compartmentOcid":"<COMPARTMENT_OCID>","includeMetrics":true,"includeLogs":true,"windowMinutes":60,"persist":true}`).

#### Optional: Toggle-Gated Live OCI Recovery (`S11`, Disabled by Default — Live Execution Deferred)
By default, `S11 recovery-service` stays in `DRY_RUN_SIMULATED`. `OciLiveRecoveryGateway` (`OCI_INSTANCE_POOL_SCALE` / `OCI_BACKEND_DRAIN`) is verified in `DRY_RUN_SIMULATED` and `MockRestServiceServer` tests only; provisioning separate `S11` OCI execution IAM groups (`manage instance-pools`, `manage load-balancers` per `NFR-SEC-003`) and running live mutations against OCI targets is deferred for later. When enabling against a non-prod sandbox:
```bash
export UACRF_RECOVERY_LIVE_ENABLED=true
export UACRF_RECOVERY_OCI_ENABLED=true
export UACRF_RECOVERY_OCI_REGION=us-ashburn-1
export UACRF_RECOVERY_OCI_LB_OCID=<LOAD_BALANCER_OCID>
export UACRF_RECOVERY_OCI_CONFIG_FILE="$HOME/.oci/config"
export UACRF_RECOVERY_OCI_PROFILE=uacrf-exec
```
Then flip the tenant live-mode toggle ON in UX01 (`/recover`) or via `POST /v1/recovery/live-mode`.

#### 4.4.1 Hosting the UACRF Control Plane on an OCI Always Free Ampere A1 VM
Provision an Always Free ARM64 VM (`VM.Standard.A1.Flex`, **4 OCPUs**, **24 GB RAM**, **100 GB** boot volume, Canonical Ubuntu `24.04` / `22.04` `aarch64`):
1. **Create Compartment & Instance:** Create an isolated compartment (for example `uacrf-pilot`), launch `VM.Standard.A1.Flex` (`4 OCPU`, `24 GB`), enable a public IPv4 address, generate & download the SSH private key (`oci_uacrf.key`), and attach a `100 GB` boot volume.
2. **Open VCN Subnet Security List:** Under the instance's Primary VNIC Subnet **Default Security List**, add ingress TCP rules for `80` and `443` (`0.0.0.0/0`) alongside `22` (SSH) while keeping Postgres (`5432`), Neo4j (`7687`), Kafka (`9092`), OPA (`8181`), and `control-core` closed to the internet.
3. **Connect Over SSH (macOS):**
   - **Option 1 (Keep key under `~/.ssh/`):**
     ```bash
     mkdir -p ~/.ssh && chmod 700 ~/.ssh
     mv ~/Downloads/oci_uacrf.key ~/.ssh/oci_uacrf.key
     chmod 600 ~/.ssh/oci_uacrf.key
     ssh -i ~/.ssh/oci_uacrf.key ubuntu@<PUBLIC_IP>
     ```
   - **Option 2 (Connect directly from `~/Downloads`):**
     ```bash
     chmod 600 ~/Downloads/oci_uacrf.key
     ssh -i ~/Downloads/oci_uacrf.key ubuntu@<PUBLIC_IP>
     ```
   - *(Note: On Oracle Linux images use `opc@<PUBLIC_IP>`. Type `yes` once when prompted to trust the host's first-time `ED25519` fingerprint. Standard OCI Ubuntu images also ship with host-level `iptables` REJECT rules — allow TCP `80` and `443` in `iptables` / `netfilter-persistent` on the VM before starting TLS ingress. On ARM64/Ampere hosts, override OPA to `openpolicyagent/opa:1.0.0-static` in `.oci-runtime/docker-compose.oci.yml`, as `openpolicyagent/opa:1.0.0` is `amd64`-only.)*

#### 4.4.2 Local Docker Dev Loop & Manual GitHub Actions Deploy to OCI
You can continue building and testing locally with Docker Desktop at any time without affecting OCI, then trigger a manual OCI rollout whenever ready:
1. **Local build & test (Mac):**
   ```bash
   # If you modified React UI code in services/edge-gateway/frontend, rebuild the bundled static assets first:
   npm --prefix services/edge-gateway/frontend run build
   # Rebuild and start local Docker Compose stack (with Chaos Workbench :8490 + unified Gateway/Portal :8080):
   docker compose --profile uacrf up -d --build
   ```
2. **GitHub Repository Secrets configured** (under **GitHub → Settings → Secrets and variables → Actions**):
   - `OCI_HOST`: `146.235.236.199`
   - `OCI_USER`: `ubuntu`
   - `OCI_SSH_PRIVATE_KEY`: full contents of `~/Downloads/oci_uacrf.key`
3. **Manual Deploy via GitHub Actions (No Redundant Preflight Wait):**
   - Commit and push your verified changes (`git push origin main`). [`.github/workflows/ci.yml`](../../.github/workflows/ci.yml) runs automated build & SSDF security checks on every push to `main`.
   - Open **GitHub → Actions → Deploy UACRF to OCI → Run workflow** (defined in [`.github/workflows/deploy-oci.yml`](../../.github/workflows/deploy-oci.yml)).
   - **`run_preflight` defaults to `false`** so manual deploys skip redundant GitHub runner re-compilation when CI already passed on `main` and jump straight to the OCI VM rollout (`~10s`). Tick `run_preflight: true` only when deploying an unverified branch.
   - The workflow preserves `/opt/uacrf/.oci-runtime/` (rotated DB/Neo4j/OIDC secrets, persistent RSA keys, Stripe runtime env, and Compose override), pulls your branch, rebuilds and restarts containers on OCI, and verifies actuator health + HTTPS OIDC discovery.

#### 4.4.3 Live OCI Deployment URLs & Edge Routing Map (`146.235.236.199`)

Caddy TLS (`https://146.235.236.199.sslip.io`) is the sole public entry point; Postgres, Neo4j, Redpanda, OPA, Temporal, `control-core`, and Chaos Workbench stay strictly loopback-only or disabled in OCI (`SPRING_PROFILES_ACTIVE=staging` with `UACRF_SANDBOX_FLUSH_ENABLED="true"` for the non-production `Nonproduction Lab` workspace while `Production Boundary` stays locked at `403 PRODUCTION_FLUSH_FORBIDDEN`).

> [!NOTE]
> **Strict Keycloak OIDC & EDGE01 JWT Enforced (`US-08-07` Complete):** `UACRF_UX_OIDC_ENABLED="true"`, `UACRF_EDGE_SECURITY_JWT_ENABLED="true"`, OPA strict fail-closed, and persistent RSA keys are active in `/opt/uacrf/.oci-runtime/docker-compose.oci.yml`. Unauthenticated visits to `/` redirect (`302`) to Keycloak PKCE login and unauthenticated `/v1/*` API calls fail closed (`401`).

| Public URL / Route | Upstream Target (VM Loopback) | Behavior / Access |
|---|---|---|
| [`https://146.235.236.199.sslip.io/`](https://146.235.236.199.sslip.io/) | `edge-gateway` (`127.0.0.1:8080`) | **Unified Operator Portal (`UX01` via `EDGE01`)** — redirects unauthenticated browsers (`302`) to Keycloak OIDC PKCE login; once signed in, serves all `32` registered SPA routes across `27` views (`/setup`, `/help`, `/control`, `/control/approvals`, `/recover`, `/journeys`, `/dependencies`, `/ai-dependencies`, `/assess`, `/assurance`, `/advisory`, `/models`, `/settings/billing`, etc.) |
| [`https://uacrf.146.235.236.199.sslip.io/`](https://uacrf.146.235.236.199.sslip.io/) | `uacrf-website` (`127.0.0.1:3000`) | **Public Executive Website (`WEB01`)** — serves `/`, `/platform`, `/guide`, `/trust`, `/request`, `/track`, `/ops`, and live Control Plane telemetry status (`/api/live-status` wired to `edge-gateway:8080`, SQLite persisted under `/opt/uacrf/.oci-runtime/website-data`) |
| [`https://146.235.236.199.sslip.io/realms/uacrf/.well-known/openid-configuration`](https://146.235.236.199.sslip.io/realms/uacrf/.well-known/openid-configuration) | `keycloak` (`127.0.0.1:8180`) | **Keycloak OIDC Discovery** (`200` JSON metadata) |
| [`https://146.235.236.199.sslip.io/realms/uacrf/account`](https://146.235.236.199.sslip.io/realms/uacrf/account) | `keycloak` (`127.0.0.1:8180`) | **Keycloak Account Console** (`200`) |
| `https://146.235.236.199.sslip.io/v1/*` | `edge-gateway` (`127.0.0.1:8080`) | **API Edge (`EDGE01` `@Order(1)`)** — fail-closed `401` without Bearer JWT |
| *Not exposed on OCI VM* | — | **Chaos Sandbox (`:8490`)** is disabled via `nonprod-only`; **`gtm-playbook`** (`:8500`) remains a separate internal sales/training tool |

#### 4.4.4 Container Architecture (`14` Running OCI Containers vs. Spring Modulith Core)
UACRF does **not** deploy separate microservice containers per domain module. On OCI, the host runs `14` active containers (`13` UACRF control-plane + backing containers from `docker-compose.yml`, plus `uacrf-website` built from `/opt/uacrf/uacrf-website`) divided into five clear layers:
* **`1` Consolidated Spring Modulith Core (`uacrf-control-core`):** Houses all `9` former core governance domains (`identity`, `catalog`, `evidence`, `graph`, `objectives`, `assessment`, `policy`, `knowledge`, `reporting`) inside one JVM process with isolated PostgreSQL schemas and `FORCE ROW LEVEL SECURITY`.
* **`3` Isolated Trust-Boundary Pods (`NFR-SEC-003` & `ADR-002`):** Kept separate by security boundary rather than microservice sprawl — `uacrf-discovery` (`S03` untrusted intake & read-only cloud IAM), `uacrf-recovery` (`S11` Temporal worker & isolated remediation roles), and `uacrf-advisory` (`S09` untrusted LLM boundary & `P7` Critic arbiter).
* **`1` Unified Edge Gateway & UI Container:** `uacrf-edge-gateway` (`EDGE01` + `UX01` on `:8080`, using ordered `@Order(1)` `/v1/**` Bearer JWT and `@Order(2)` OIDC PKCE + XOR SPA CSRF chains).
* **`1` Public Website Container:** `uacrf-website` (`WEB01`, Next.js 15 + SQLite volume `/opt/uacrf/.oci-runtime/website-data:/app/data`, served via Caddy at `https://uacrf.146.235.236.199.sslip.io/`).
* **`8` Supporting Engine & Data Dependencies:** `uacrf-postgres`, `uacrf-neo4j`, `uacrf-redpanda`, `uacrf-s3-worm`, `uacrf-keycloak`, `uacrf-opa`, `uacrf-temporal`, and `uacrf-otel-collector` (plus two one-shot init containers `uacrf-neo4j-init` / `uacrf-s3-init` that exit after bootstrap, while optional `uacrf-ml-trainer` and `uacrf-chaos-workbench` remain disabled on OCI).

#### 4.4.5 Logging Into the OCI Operator Portal (`Keycloak OIDC`)
1. Open [`https://146.235.236.199.sslip.io/`](https://146.235.236.199.sslip.io/) — unauthenticated sessions redirect (`302`) automatically to the UACRF-branded Keycloak Sign-In screen (`infra/keycloak/themes/uacrf`, `loginTheme: "uacrf"`, mount `/opt/uacrf/infra/keycloak/themes:/opt/keycloak/themes:ro`).
   * **Verify Environment Switching & Sandbox Purge:** Use the topbar **Environment Switcher** (`POST /api/context/environment`, persisted in the HTTP session under OIDC) to switch between **`Nonproduction Lab (SANDBOX)`** and **`Production Boundary (LIVE)`**; the single **`Purge Sandbox`** button appears on `/setup` only when `Nonproduction Lab` is active.
   * **Verify RP-Initiated Sign Out:** Clicking **Sign Out** in the authenticated top bar submits a CSRF-protected `POST /logout` (`X-XSRF-TOKEN`), clears the Spring session/`JSESSIONID`, terminates the Keycloak SSO session via `.../protocol/openid-connect/logout`, and lands cleanly on the matching UACRF-branded `/logged-out` screen (`Sign In with SSO`) rather than silently re-authenticating.
2. Provisioned realm accounts (roles aligned with dual-custody separation of duties):
   - `maya.chen` (`uacrf_service_owner`, `uacrf_tenant_admin`) — setup, connections, billing & primary approvals
   - `luis.romero` (`uacrf_responder`) — operations & independent second-person approval
   - `daniel.reed` (`uacrf_platform_auditor`, `uacrf_tenant_admin`) — compliance, Assurance Rooms & admin
3. Rotated OCI passwords live out-of-repo in `/opt/uacrf/.oci-runtime/uacrf-realm.json`. To inspect or set a new password via SSH:
   ```bash
   ssh -i ~/Downloads/oci_uacrf.key ubuntu@146.235.236.199 \
     "grep -B1 -A4 'credentials\|username' /opt/uacrf/.oci-runtime/uacrf-realm.json"
   ```
   Or update a user password directly in live Keycloak:
   ```bash
   source /opt/uacrf/.oci-runtime/oci.env
   sudo docker exec uacrf-keycloak /opt/keycloak/bin/kcadm.sh config credentials \
     --server http://127.0.0.1:8080 --realm master --user admin --password "$KEYCLOAK_ADMIN_PASS"
   sudo docker exec uacrf-keycloak /opt/keycloak/bin/kcadm.sh set-password \
     -r uacrf --username maya.chen --new-password '<YOUR_NEW_PASSWORD>'
   ```

---

### 4.5 OpenTelemetry Collector (`OTEL`) — Local Collector Setup
1. Start the bundled collector from `docker-compose up -d otel-collector` (listens on OTLP gRPC `:4317` and HTTP `:4318` per [otel-collector-config.yaml](../../infra/otel/otel-collector-config.yaml)).
2. Point instrumented services at `OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318`.
3. `OtelReceiverAdapter` is enabled by default via `UACRF_DISCOVERY_OTEL_ENABLED=true` (`UACRF_DISCOVERY_OTEL_ENDPOINT=http://otel-collector:4318`); normalized runtime observations can also be pushed directly to `POST /v1/telemetry/events`.

---

### 4.6 Complex Multi-Cloud Resilience Lab (`AWS` + `GCP` + `Azure` + `OCI` via Terraform)

If you want to stand up a **realistic multi-region, multi-cloud architecture** (beyond single read-only IAM checks) packed with intentional `KMS_KEY`, `IDP`, and `DNS` shared-fate SPOF traps to exercise live `S03`, `S06`, `S07` `P5`, `S05`, and `S11` HITL flows, use [`infra/terraform/complex-multicloud-lab/`](../../infra/terraform/complex-multicloud-lab/README.md):

* **Where Resources Are Created:** Provisioned directly inside **your own active cloud accounts** via your local credentials (`~/.aws`, `~/.config/gcloud` + `gcp_project_id`, `~/.azure` + `azure_subscription_id`, `~/.oci` + `oci_tenancy_ocid` / `oci_compartment_ocid`) only when `./run-lab.sh apply` runs:
  * **AWS (`enable_aws = true` default):** `us-east-1` (Primary) & `us-west-2` (DR) — VPCs, Lambdas, API Gateway v2, SQS Primary/DLQ, DynamoDB, KMS-encrypted S3 Object Lock ledger + DR bucket, Route 53 private zone, CloudWatch Logs/Alarms, and Read-Only `S03` IAM role (*+ optional EKS*).
  * **GCP (`enable_gcp = false` default):** `us-central1` (Primary) & `us-east1` (DR) — Cloud Run v2 (`fraud-scorer` + `ai-concierge`), Pub/Sub topics + DLQ, GCS bucket, shared runtime SA + Cloud DNS zone, and Read-Only `S03` Service Account (*+ optional GKE Autopilot + Cloud SQL*).
  * **Azure (`enable_azure = false` default):** `eastus2` (Primary RG) & `westus2` (DR RG) — VNets, shared Key Vault, Service Bus namespace/queue, GRS Storage Account, Linux Function App, and Entra Read-Only App (*+ optional AKS*).
  * **OCI (`enable_oci = false` default):** `us-ashburn-1` — VCN/Subnet, OCI Vault + CMK, WORM Retention-Locked Object Storage bucket, OCI Streaming, and Read-Only IAM group/policy.
* **Isolation & Cost Control:** Uses randomized `uacrf-lab-<6-hex>` naming, isolated CIDRs (`10.40/41/50/51/60`), `force_destroy = true` on AWS/GCP buckets for clean `./run-lab.sh destroy`, and `enable_kubernetes_and_db = false` by default so serverless/lightweight tests cost pennies.
* **Commands (Uses Local `terraform` or Docker `hashicorp/terraform:1.10.5`):**
  ```bash
  cd infra/terraform/complex-multicloud-lab
  cp terraform.tfvars.example terraform.tfvars
  ./run-lab.sh check && ./run-lab.sh validate && ./run-lab.sh apply
  ./run-lab.sh wire-uacrf    # Registers connections & normalizes assets into :8080/services#promotion-inbox
  ./run-lab.sh chaos-drift   # Injects checkout-api fault signal -> observe :8080/control
  ./run-lab.sh destroy       # Clean teardown when evaluation ends
  ```
