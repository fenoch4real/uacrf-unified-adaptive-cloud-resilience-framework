# UACRF Complex Multi-Cloud Resilience Testbed (`AWS` + `GCP` + `Azure` + `OCI`)

Modular Terraform topology + orchestration script built specifically to exercise **UACRF live (`S02`, `S03`, `S04`, `S05`, `S06`, `S07`, `S10`, `S11`, `S14`)** against real multi-region cloud accounts with **intentional cross-region & cross-cloud SPOF traps**.

## What It Provisions (Per Enabled Hyperscaler)

| Cloud | Primary + DR Regions | Workloads & Resources Tagged (`uacrf_service`) | Intentional `P5` Shared-Fate SPOF Traps |
|---|---|---|---|
| **AWS (`aws.tf`)** | `us-east-1` + `us-west-2` | Multi-region VPCs, Node.js Lambdas (`checkout-ingress`, `payment-auth-dr`), API Gateway v2, SQS Primary + DLQ, DynamoDB, S3 Object Lock ledger & DR bucket, CloudWatch Logs + DLQ alarm, Read-Only `S03` IAM role (`Optional EKS`) | Shared CMK `aws_kms_key` across both regions + single `aws_route53_zone` (`KMS_KEY`, `DNS`) |
| **GCP (`gcp.tf`)** | `us-central1` + `us-east1` | Cloud Run v2 (`fraud-scorer`, `fraud-scorer-dr`, `ai-concierge`), Pub/Sub event spine + DLQ, GCS artifacts bucket, Read-Only `S03` Service Account (`Optional GKE Autopilot + Cloud SQL`) | Single `google_service_account` (`IDP`) + single `google_dns_managed_zone` (`DNS`) shared across primary/DR & AI |
| **Azure (`azure.tf`)** | `eastus2` + `westus2` | Multi-region VNets/Resource Groups, Azure Function App (`claims-fn`), Service Bus namespace + queue, Storage Account, Read-Only Entra App (`Optional AKS`) | Single `azurerm_key_vault` shared across primary & DR regions (`KMS_KEY`) |
| **OCI (`oci.tf`)** | `us-ashburn-1` | VCN + Subnet, OCI Object Storage WORM Retention-Locked bucket, OCI Streaming (`ledger-archive-stream`), OCI Vault & AES master key, Read-Only IAM policy | Shared OCI Vault master key (`KMS_KEY`) |

> **Cost Control:** By default (`enable_kubernetes_and_db = false`), the lab uses serverless/lightweight managed resources costing pennies during short evaluation runs. Flip `enable_kubernetes_and_db = true` in `terraform.tfvars` to provision full **EKS / GKE Autopilot / AKS** Kubernetes clusters and **Cloud SQL** instances.

---

## Quick Usage (Zero Local Terraform Install Needed)

`run-lab.sh` automatically uses local `terraform` or falls back to Dockerized `hashicorp/terraform:1.10.5` mounting your `~/.aws`, `~/.config/gcloud`, `~/.azure`, and `~/.oci` credentials:

```bash
cd infra/terraform/complex-multicloud-lab
cp terraform.tfvars.example terraform.tfvars
# Edit terraform.tfvars to enable AWS / GCP / Azure / OCI and set project/subscription/tenancy IDs

./run-lab.sh check       # Verify CLI creds + UACRF :8080 health
./run-lab.sh validate    # Validate Terraform schemas offline
./run-lab.sh plan        # Preview exact multi-cloud resources
./run-lab.sh apply       # Provision enabled clouds & write lab-outputs.json
./run-lab.sh wire-uacrf  # Register read-only connections & populate S03 -> /services#promotion-inbox
./run-lab.sh chaos-drift # Inject live fault telemetry into checkout-api -> check :8081/control
./run-lab.sh destroy     # Tear down all provisioned cloud resources cleanly
```
