# UACRF Local & Multi-Cloud Enterprise Deployment Infrastructure (`GCP`, `AWS`, `Azure`, `OCI`)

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

## 2. Zero-Trust Four-Cloud Network, Identity & Infrastructure Topology

![UACRF Zero-Trust Network, Identity, OPA & Four-Cloud Topology](../assets/uacrf-zero-trust-deployment.svg)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    subgraph IdentityTrust["Identity & Cryptographic Trust Plane"]
        IDP["Keycloak / Corporate OIDC + MFA (OIDC Federation -> GCP / AWS / Azure / OCI)"]
        KMS["Vault Transit / Cloud HSM (AWS KMS, GCP KMS, Azure Key Vault, OCI Vault · FIPS 140-3)"]
        CIAM["CI/CD Provenance & OPA Policy Signing"]
    end

    subgraph ControlPlane["UACRF Control Plane (Private VPC / VCN + Istio mTLS Mesh)"]
        EDGE["EDGE01 JWT Gateway (:8080) & UX01 Portal (:8081)"]
        CoreSvc["Core Services (S01..S14 Spring Boot Pods + HPA/PDB)"]
        PG[("PostgreSQL 17 Multi-AZ (RLS + PITR Encrypted)")]
        KAFKA[("Kafka / Redpanda TLS Event Mesh")]
        NEO[("Neo4j 5.26 Enterprise Cluster")]
        WORM[("WORM Storage (S3 Object Lock / GCS Lock / Azure Immutable / OCI Retention)")]
        OPA["OPA Bundle Server"]
        TEMP["Temporal Durable Cluster"]
    end

    subgraph CloudGCP["GCP Production Boundary (Cloud Interconnect)"]
        GCP_RO["Read-Only Service Account (Asset Inventory + Monitoring)"]
        GCP_ACT["Scoped GKE / Cloud Run Rollback Identity (P3 Nonce)"]
    end

    subgraph CloudAWS["AWS Production Boundary (AWS PrivateLink)"]
        AWS_RO["Read-Only IAM Cross-Account Role (Config + CloudWatch)"]
        AWS_ACT["Scoped EKS / ECS Action Identity (P3 Nonce)"]
    end

    subgraph CloudAzure["Azure Production Boundary (ExpressRoute / Private Link)"]
        AZ_RO["Read-Only Entra Managed Identity (Resource Graph + Monitor)"]
        AZ_ACT["Scoped AKS / Container Apps Action Identity (P3 Nonce)"]
    end

    subgraph CloudOCI["OCI Production Boundary (FastConnect / Service Gateway)"]
        OCI_RO["Read-Only OCI Dynamic Group (Resource Search + Cloud Guard + APM)"]
        OCI_ACT["Scoped OKE / OCI Functions Action Identity (P3 Nonce)"]
    end

    EDGE --> CoreSvc
    CoreSvc <--> IDP
    CoreSvc --> KMS
    CoreSvc --> PG
    CoreSvc <--> KAFKA
    CoreSvc --> NEO
    CoreSvc --> WORM
    CoreSvc --> OPA
    CoreSvc --> TEMP

    CoreSvc -->|Read-Only PII-Scrubbed Ingestion| GCP_RO & AWS_RO & AZ_RO & OCI_RO
    CoreSvc -.->|Single-Use Signed P3 Execution| GCP_ACT & AWS_ACT & AZ_ACT & OCI_ACT

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class IDP,CIAM,CoreSvc,OPA,TEMP,GCP_ACT,AWS_ACT,AZ_ACT,OCI_ACT coreStyle;
    class EDGE advisoryStyle;
    class KMS,PG,KAFKA,NEO,WORM storageStyle;
```

## 3. Compliance & Resilience Controls Mapped to Cloud Infrastructure
- **Separate Read-Only vs. Action Identities Across All 4 Clouds:** Discovery (`S03`) uses zero-write OIDC-federated identities (`GCP Service Account`, `AWS AssumeRole`, `Azure Managed Identity`, `OCI Dynamic Group`), while recovery (`S11`) assumes short-lived execution roles strictly gated by `P3` single-use RS256 JWS tokens and target allowlists.
- **Cross-Cloud Correlation-Domain Mapping (`P5`):** UACRF explicitly inspects whether multi-cloud paths (`AWS`, `GCP`, `Azure`, `OCI`) share underlying failure domains such as federated IdP, global DNS, shared KMS/Vault, or upstream third-party AI APIs.
- **Data Residency & Immutable Retention (`GDPR`, `HIPAA`, `DORA`):** Regional clusters pin PostgreSQL, Neo4j, and native cloud WORM buckets (**AWS S3 Object Lock**, **GCS Bucket Lock**, **Azure Immutable Blob**, **OCI Object Storage Retention Rules**) inside approved jurisdictions (`US`, `EU`).
- **PCI DSS v4.0 / FedRAMP Enclaves:** Cardholder Data Environments and FedRAMP workloads isolate telemetry collectors behind private interconnects (`PrivateLink`, `Cloud Interconnect`, `ExpressRoute`, `OCI Service Gateway`) with PII/PHI/PAN scrubbing prior to leaving the customer boundary.

## 4. Multi-Cloud Sandbox Connection & Onboarding Guide (`GCP`, `AWS`, `Azure`, `OCI`, `OTel`)

You do **not** need to install UACRF inside a cloud account to scan that account. Keep UACRF running locally (or in SaaS) and connect `S03` read-only (`NFR-SEC-003` — strictly separated from any `S11` recovery identity). Never commit cloud JSON keys or tokens to Git; store keys outside the repo (for example under `~/.config/`).

### Provider Live-Auth Readiness Matrix

| Provider | Live API Endpoint (`S03`) | Auth Implemented Today | Live Sandbox Status |
|---|---|---|---|
| **GCP** | `cloudasset.googleapis.com/v1` + `monitoring.googleapis.com/v3` + `logging.googleapis.com/v2` | Native `GcpCredentialProvider` (Service Account RS256 JWT + `authorized_user` ADC refresh + explicit bearer token) | **Verified live** (`uacrf-sandbox-123`: Asset Inventory + Cloud Monitoring + Cloud Audit Logs) |
| **AWS** | `resource-explorer-2.<region>.amazonaws.com/Search` + `monitoring.<region>.amazonaws.com` + `logs.<region>.amazonaws.com` | Native `AwsSigV4SignerSupport` + `AwsCredentialProvider` (`AWS4-HMAC-SHA256`, STS `AssumeRole`, `~/.aws/credentials`, `AWS_*` env) | **Verified live** (`us-west-2` aggregator: Resource Explorer 2 + CloudWatch Metrics `ListMetrics`/`GetMetricData` + CloudWatch Logs `DescribeLogGroups`/`FilterLogEvents`) |
| **Azure** | `management.azure.com/providers/Microsoft.ResourceGraph/resources` + `Microsoft.Insights/metrics` + Activity Logs | Native `AzureCredentialProvider` (Entra ID `client_credentials` auto-refresh, `~/.config/azure/uacrf-azure-sandbox.json`, `AZURE_*` env, bearer token) | **Verified live** (Entra ID OAuth2 + Azure Resource Graph + Azure Monitor Metrics & Activity Logs) |
| **OCI** | `query.<region>.oci.oraclecloud.com/20180409/resources` + `telemetry.<region>.oci.oraclecloud.com` + `audit.<region>.oci.oraclecloud.com` | Native `OciRequestSignerSupport` (`Signature version="1"` RSA-SHA256, `~/.oci/config` INI + unencrypted PKCS#8/PKCS#1 PEM, `OCI_*` env, bearer proxy) | **Verified live** (`us-sanjose-1` tenancy: OCI Resource Search + PII-scrubbed IAM/Policy normalization + OCI Audit Events; Monitoring metrics mock-verified) |
| **OTel** | `http://otel-collector:4318` | `OtelReceiverAdapter` + [otel-collector-config.yaml](../../infra/otel/otel-collector-config.yaml) | Local OTLP collector runs debug pipeline; HTTP forwarding into `/v1/telemetry/events` optional next step |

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
   - `Logs Viewer` (`roles/logging.viewer`) *(if adding later, open **IAM & Admin -> IAM**, edit `uacrf-discovery-ro`, click **+ Add Another Role -> Logs Viewer**, and wait ~30–60s for IAM propagation)*
   - `Browser` (`roles/browser`)
   *(Note: UACRF stores only compact change/error signals + `logging://` pointers from Cloud Audit Logs—never duplicating raw log archives.)*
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
1. **Enable AWS Resource Explorer Aggregator:** Open **AWS Console -> AWS Resource Explorer** in your target region (for example `us-west-2` or `us-east-1`), choose **Turn on Resource Explorer -> Quick setup** to create an **Aggregator index** and default view, and allow 1–2 minutes for resources to index.
2. **Create Read-Only IAM Identity (`uacrf-discovery-ro`):**
   - Open **IAM -> Users -> Create user** (for direct `~/.aws/credentials` testing) or **IAM -> Roles** (for cross-account STS `AssumeRole`), named `uacrf-discovery-ro`.
   - Attach strictly read-only AWS managed policies (never attach write/recovery permissions per `NFR-SEC-003`):
     - `AWSResourceExplorerReadOnlyAccess`
     - `CloudWatchReadOnlyAccess`
     - `CloudWatchLogsReadOnlyAccess`
     - Optional: `ViewOnlyAccess`
3. **Save Credentials Outside the Repo (`~/.aws/credentials`):**
   - In **IAM -> Users -> `uacrf-discovery-ro` -> Security credentials -> Create access key** (select *Local code*).
   - Store the key pair in a regular INI **file** at `~/.aws/credentials` with `chmod 600 ~/.aws/credentials` (important: `~/.aws/credentials` must be a **file**, not a directory):
     ```ini
     [uacrf-ro]
     aws_access_key_id = <YOUR_READONLY_ACCESS_KEY_ID>
     aws_secret_access_key = <YOUR_READONLY_SECRET_ACCESS_KEY>
     region = us-west-2
     ```
   - Verify outside the repo with AWS CLI (or Dockerized `amazon/aws-cli`):
     ```bash
     AWS_PROFILE=uacrf-ro aws sts get-caller-identity
     ```
4. **Optional Sample Sandbox Resource:** Create a tiny S3 bucket (`uacrf-sandbox-assets-...`) or SQS queue so inventory & CloudWatch metrics show workloads right away.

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
2. **Create Read-Only Service Principal (`uacrf-discovery-ro`):** Go to **Microsoft Entra ID -> App registrations -> + New registration** (`uacrf-discovery-ro`), copy the **Application (client) ID** and **Directory (tenant) ID**, and under **Certificates & secrets** create a **Client secret** (or configure federated OIDC). Save it outside the repo (`~/.config/azure/uacrf-azure-sandbox.json`, `chmod 600`) with keys `{"tenantId":"...","clientId":"...","clientSecret":"..."}`.
3. **Assign Read-Only RBAC Roles:** In **Subscriptions -> Access control (IAM) -> + Add role assignment**, grant ONLY:
   - `Reader`
   - `Monitoring Reader`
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
   - Open **OCI Console -> Governance & Administration -> Tenancy details**. Copy your **Tenancy OCID** (`ocid1.tenancy.oc1..aaaa...`) and note your **Home Region identifier** (for example `us-ashburn-1`, `us-phoenix-1`, or `us-sanjose-1` — not just the display city name).
   - Open **Identity & Security -> Compartments** to copy your sandbox **Compartment OCID** (or use the root Tenancy OCID to scan the whole tenancy).
2. **Create BOTH a Read-Only Group AND a Dedicated Service User (`uacrf-discovery-ro`):**
   - Policy statements target a **Group**, while API signing keys live on a **User** inside that Group (create a dedicated read-only user rather than generating keys on your Tenancy Admin account).
   - **If you only see Dynamic Groups under *Identity & Security*:** Open **Identity & Security -> Domains -> Default domain** (on older non-domain tenancies, *Groups* and *Users* appear directly under *Identity & Security*):
     1. Go to **Groups -> Create group**: enter name `uacrf-discovery-ro` and click **Create**.
     2. Go to **Users -> Create user**: enter `uacrf-discovery-ro` for First/Last/Username (provide a service email if your domain form requires one), assign it to the `uacrf-discovery-ro` group, and click **Create**.
   - *(Dynamic Groups are only needed later if deploying UACRF inside OCI Compute/OKE using Instance Principals — skip them for local API-key polling.)*
3. **Create the Read-Only IAM Policy at the Root Compartment:**
   - Go to **Identity & Security -> Policies**, verify the left-hand Compartment filter is set to your **root compartment** (required for `in tenancy` rules), and click **Create Policy**.
   - Set **Name:** `uacrf-discovery-ro-policy`
   - Click **Show manual editor** and paste these three read-only statements (never attach `use` or `manage` permissions per `NFR-SEC-003`):
     ```text
     Allow group uacrf-discovery-ro to inspect all-resources in tenancy
     Allow group uacrf-discovery-ro to read metrics in tenancy
     Allow group uacrf-discovery-ro to read audit-events in tenancy
     ```
   - *(Note: If your `uacrf-discovery-ro` group was created inside a non-default Identity Domain, qualify the group name as `Allow group '<DomainName>'/'uacrf-discovery-ro' to ...`; in `Default` domain, OCI Console also accepts `'Default'/'uacrf-discovery-ro'`.)*
4. **Generate the API Signing Key & Save Plain-Text `~/.oci/config` Outside the Repo:**
   - Open **Identity & Security -> Domains -> Default domain -> Users -> `uacrf-discovery-ro`** -> **API keys** -> **Add API key** -> **Generate API key pair**:
     1. Click **Download private key** (`.pem`) and move it outside the repo into `~/.oci/` with restricted permissions:
        ```bash
        mkdir -p ~/.oci
        mv ~/Downloads/*.pem ~/.oci/uacrf_ro_api_key.pem
        chmod 600 ~/.oci/uacrf_ro_api_key.pem
        ```
     2. Click **Add** inside the modal (important — closing before clicking **Add** discards the public key registration on the user).
     3. From the **Configuration File Preview** modal, copy the `user`, `fingerprint`, `tenancy`, and `region` values, and save a **plain-text** file named **exactly `~/.oci/config`** (no `.txt` or `.rtf` extension):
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
   - **macOS TextEdit pitfall:** TextEdit defaults to Rich Text (`config.rtf`), which causes config parsing to fail. Either write `~/.oci/config` via `cat <<'EOF' > ~/.oci/config` above, or in TextEdit use **Format -> Make Plain Text** (`Shift+Cmd+T`) and save without an extension (`file ~/.oci/config` should report `ASCII text`).
   - **Key format note:** UACRF's `OciRequestSignerSupport` accepts unencrypted **PKCS#8** and **PKCS#1** RSA `.pem` keys and automatically strips trailing metadata lines appended by OCI Console (such as `OCI_API_KEY` after `-----END PRIVATE KEY-----`). Encrypted keys with passphrases are not supported directly.
5. **Optional Sample Sandbox Resource (for Monitoring Metrics):**
   - Even on an empty tenancy, Resource Search and Audit immediately return IAM/Policy inventory and Identity Control Plane audit events (`logs > 0`, `metrics = 0`). To see live OCI **Monitoring metrics** as well, create one tiny Object Storage bucket (`uacrf-sandbox-assets`) or Compute/VCN resource in your configured `region`.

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

---

### 4.5 OpenTelemetry Collector (`OTEL`) — Local Collector Setup
1. Start the bundled collector from `docker-compose up -d otel-collector` (listens on OTLP gRPC `:4317` and HTTP `:4318` per [otel-collector-config.yaml](../../infra/otel/otel-collector-config.yaml)).
2. Point instrumented services at `OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318`.
3. `OtelReceiverAdapter` is enabled by default via `UACRF_DISCOVERY_OTEL_ENABLED=true` (`UACRF_DISCOVERY_OTEL_ENDPOINT=http://otel-collector:4318`); normalized runtime observations can also be pushed directly to `POST /v1/telemetry/events`.
