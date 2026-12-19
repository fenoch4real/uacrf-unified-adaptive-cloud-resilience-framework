# UACRF Complex Multi-Cloud Resilience Testbed (`AWS` + `GCP` + `Azure` + `OCI`)

Modular, production-realistic Terraform topology + orchestration script built specifically to exercise **UACRF live (`S02`, `S03`, `S04`, `S05`, `S06`, `S07`, `S10`, `S11`, `S14`)** against real multi-region cloud accounts with **intentional cross-region & cross-cloud `P5` single points of failure (`KMS_KEY`, `IDP`, `DNS`)**.

> **Zero-Cloud Chaos Sandbox Preview (`http://127.0.0.1:8490`):** Want to preview the 19-node `Terraform 4-Cloud Complex Lab` (`tf-lab-all`, including normalized per-cloud AI agents and `USES_MODEL` edges) or toggle individual `AWS`/`GCP`/`Azure`/`OCI` stacks, `K8s & DB` stores, `Shared KMS/IdP/DNS` SPOFs, and `Initial SLI %` before provisioning live cloud accounts? Open **Chaos Sandbox (`:8490`)** (or click **Open Chaos Sandbox (:8490)** from UACRF `/setup`) and push Terraform test topologies directly into your non-production UACRF workspace (`/`, `/dependencies`, `/agents`, `/ai-dependencies`, `/models`, `/control`, `/assess`). UACRF itself stays strictly free of built-in demo/Terraform fixtures.

---

## 1. Where Cloud Resources Are Created (Accounts, Credentials & Isolation)

Resources are provisioned **exclusively inside your own cloud accounts / projects / subscriptions / tenancies** whenever you run `./run-lab.sh apply`. Nothing runs inside UACRF Docker containers or any shared external account, and **no cloud resources exist until you explicitly apply**.

| Provider | Target Scope & Credentials Used by `run-lab.sh` | Enable Flag (`terraform.tfvars`) | Default Regions / Locations |
|---|---|---|---|
| **AWS** (`aws.tf`) | Active AWS Account from `~/.aws` profile or `AWS_ACCESS_KEY_ID` / `AWS_SECRET_ACCESS_KEY` / `AWS_SESSION_TOKEN` (`sts get-caller-identity`) | `enable_aws = true` | Primary: **`us-east-1`** · DR: **`us-west-2`** · Global IAM & Route 53 |
| **GCP** (`gcp.tf`) | Project ID in `gcp_project_id`, authenticated via `~/.config/gcloud` or `GOOGLE_APPLICATION_CREDENTIALS` | `enable_gcp = false` | Primary: **`us-central1`** · DR: **`us-east1`** · GCS: **`US`** · Global IAM & Cloud DNS |
| **Azure** (`azure.tf`) | Subscription ID in `azure_subscription_id` / `ARM_SUBSCRIPTION_ID`, authenticated via `~/.azure` or `ARM_CLIENT_*` | `enable_azure = false` | Primary RG (`*-rg-primary`): **`eastus2`** · DR RG (`*-rg-dr`): **`westus2`** · Global Entra ID |
| **OCI** (`oci.tf`) | Tenancy (`oci_tenancy_ocid`) & Compartment (`oci_compartment_ocid`), via `~/.oci` or `OCI_CLI_*` | `enable_oci = false` | Primary: **`us-ashburn-1`** · Secondary var: **`us-phoenix-1`** · Tenancy IAM |

### Isolation & Zero Blast-Radius Guarantees
* **Unique Run Prefix:** Generates a randomized suffix (`uacrf-lab-<6-hex>`, e.g. `uacrf-lab-a3f91c`) so names never collide with existing workloads.
* **Dedicated Networking:** Isolated VPC/VNet CIDRs (`10.40.0.0/16`, `10.41.0.0/16`, `10.50.0.0/16`, `10.51.0.0/16`, `10.60.0.0/16`).
* **Clean Teardown:** `force_destroy = true` on AWS/GCP buckets and clean resource tagging (`managed_by = "uacrf-complex-multicloud-lab"`) ensure `./run-lab.sh destroy` removes everything cleanly in one command.
* **Read-Only UACRF Separation (`NFR-SEC-003`):** Each cloud creates a strictly read-only discovery identity (`AWSResourceExplorerReadOnlyAccess` / `roles/cloudasset.viewer` / Azure `Reader` + `Monitoring Reader` / OCI `inspect all-resources`), separated completely from recovery credentials.

---

## 2. Multi-Layer Architecture & Intentional `P5` SPOF Traps

Every resource carries normalized `uacrf_service` / `uacrf:service` tags (`checkout-api`, `payments-core`, `settlement-worker`, `claims-gateway`, `ledger-archive`, `ai-triage-agent`, `ai-concierge`, `ai-claims-agent`, `ai-ledger-advisor`) and AI workloads add normalized `uacrf_workload_kind = "AGENT"` + `uacrf_ai_fallback = "deterministic-rules"` tags so UACRF `S03` normalizes infrastructure and AI across clouds without vendor-locked assumptions:

| Cloud | Workloads & Multi-Region Resources | Intentional Shared-Fate SPOF Traps (`S07` `P5`) | Heavy Mode (`enable_kubernetes_and_db = true`) |
|---|---|---|---|
| **AWS** | Primary (`us-east-1`) + DR (`us-west-2`) VPCs/Subnets, Lambdas (`checkout-ingress`, `payment-auth-dr`, normalized `ai-triage-agent` with `AGENT` + `deterministic-rules` tags), API Gateway v2 HTTP API, SQS Primary + DLQ, DynamoDB, KMS-encrypted S3 Object Lock ledger + DR bucket (public access blocked), CloudWatch Log Group & DLQ alarm, Read-Only IAM Role | Single `aws_kms_key` (`shared_settlement_cmk`, **`KMS_KEY`**) + single `aws_route53_zone` (**`DNS`**) shared across Primary & DR | Adds **Amazon EKS** cluster (`checkout_cluster`) |
| **GCP** | Cloud Run v2 (`fraud-scorer` in `us-central1`, `fraud-scorer-dr` in `us-east1`, normalized `ai-concierge` with `AGENT` + `deterministic-rules` labels), Pub/Sub event spine + DLQ, GCS bucket, Read-Only Service Account | Single `google_service_account` (`shared_runtime_identity`, **`IDP`**) + single private Cloud DNS zone (**`DNS`**) shared across Primary, DR, & AI | Adds **GKE Autopilot** cluster + **Cloud SQL Postgres 16** |
| **Azure** | `eastus2` + `westus2` Resource Groups & VNets, Service Bus namespace + `claims-intake` queue, GRS Storage Account, Linux Function Apps (`claims-fn`, normalized `ai-claims-agent` with `AGENT` + `deterministic-rules` tags), Entra Read-Only App & Principal | Single `azurerm_key_vault` (`shared_kv`, **`KMS_KEY`**) shared across regions | Adds **Azure AKS** cluster |
| **OCI** | VCN + Subnet (`10.60.0.0/16`), Object Storage WORM Retention-Locked bucket (7-day retention rule encrypted with OCI KMS), OCI Streaming (`ledger-archive-stream`, normalized `ai-ledger-advisor` stream with `AGENT` + `deterministic-rules` freeform tags), Read-Only IAM Group & Policy | Shared OCI Vault master key (`shared_master_key`, **`KMS_KEY`**) | *(Extensible for OKE / ADB)* |

> **Cost & Provisioning Dial:** Keeping `enable_kubernetes_and_db = false` (default) uses serverless/lightweight resources costing pennies during short evaluations and finishes quickly; setting `enable_kubernetes_and_db = true` provisions managed Kubernetes (`EKS`, `GKE`, `AKS`) and `Cloud SQL` (takes ~15–30 minutes and incurs standard cluster/DB hourly rates).

---

## 3. End-to-End Execution & Live UACRF Walkthrough

`run-lab.sh` automatically uses local `terraform` or falls back transparently to Dockerized `hashicorp/terraform:1.10.5` — **no local Terraform installation is required**:

```bash
cd infra/terraform/complex-multicloud-lab
cp terraform.tfvars.example terraform.tfvars
# Edit terraform.tfvars to enable AWS / GCP / Azure / OCI and set project/subscription/tenancy IDs

./run-lab.sh check        # 1. Verify local CLI credentials & live UACRF :8080 health
./run-lab.sh validate     # 2. Offline HCL + 7-provider schema validation
./run-lab.sh plan         # 3. Inspect exact resources before creating anything
./run-lab.sh apply        # 4. Provision enabled clouds & emit lab-outputs.json
./run-lab.sh wire-uacrf   # 5. Register S03 read-only connections & populate /services#promotion-inbox + Neo4j
./run-lab.sh chaos-drift  # 6. Inject fault telemetry into checkout-api -> observe /control & /recover
./run-lab.sh destroy      # 7. Destroy all provisioned multi-cloud resources cleanly
```

### What to Verify in UACRF (`http://127.0.0.1:8081`) After `./run-lab.sh wire-uacrf`
1. **`/settings/connections`:** Inspect your newly registered `AWS` / `GCP` / `Azure` / `OCI` `READ_ONLY` connectors with exact account IDs, regions, and role ARNs/SA emails.
2. **`/services#promotion-inbox`:** Promote the real discovered services (`checkout-api`, `payments-core`, `settlement-worker`, `claims-gateway`, `ledger-archive`, plus normalized AI agents `ai-triage-agent`, `ai-concierge`, `ai-claims-agent`, `ai-ledger-advisor`) into your governed catalog.
3. **`/journeys`, `/dependencies` & `/agents`:** Map them into a customer workflow (e.g., *Global Checkout & Settlement*) and inspect both conventional services and `AIModel` (`USES_MODEL`) nodes on one cross-cloud Neo4j graph (`S06`).
4. **`/assess`:** Run a `P5` Path-Independence assessment and inspect how UACRF catches the intentional **`KMS_KEY`**, **`IDP`**, and **`DNS`** shared-fate SPOFs inside an RS256-sealed `DecisionEnvelope` (`P1`).
5. **`/control` & `/recover`:** Run `./run-lab.sh chaos-drift` to observe critical degradation on `checkout-api`, verify `OPA` + two-person approval custody (`/control/approvals`), and execute/verify Human-in-the-Loop recovery (`PROPOSED_AWAITING_HUMAN` -> **Confirm & Verify** against live `S05` health checks).
6. **`/assurance`:** Generate/inspect `OSCAL 1.1.2` crosswalk proof across all `13` regulatory frameworks backed by the lab run.

*(Validated offline with `terraform validate` across `hashicorp/aws`, `google`, `azurerm`, `azuread`, `oracle/oci`, `archive`, `random`, and scanned cleanly with `aquasec/trivy:0.60.0` at `0` `CRITICAL`/`HIGH` IaC findings.)*
