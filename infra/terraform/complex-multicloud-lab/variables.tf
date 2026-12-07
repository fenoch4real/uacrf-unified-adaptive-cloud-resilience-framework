variable "lab_prefix" {
  description = "Short lowercase prefix appended with a random hex suffix to avoid global bucket/vault name collisions."
  type        = string
  default     = "uacrf-lab"
}

variable "environment" {
  description = "Environment label attached to cloud resources and tags."
  type        = string
  default     = "sandbox"
}

variable "sector_profile" {
  description = "Critical Sector label aligning with UACRF S02."
  type        = string
  default     = "FINANCE"
}

variable "external_id" {
  description = "Optional STS ExternalId used by UACRF S03 AWS assume-role checks."
  type        = string
  default     = "uacrf-lab-ext-2026"
}

variable "enable_aws" {
  description = "Deploy multi-region AWS topology (VPCs, Lambda, API GW, SQS, DynamoDB, Route53 DNS, shared KMS, S3 Object Lock)."
  type        = bool
  default     = true
}

variable "enable_gcp" {
  description = "Deploy multi-region GCP topology (Cloud Run primary/DR, Pub/Sub, GCS Bucket Lock, shared Cloud DNS & SA, Monitoring alerts)."
  type        = bool
  default     = false
}

variable "enable_azure" {
  description = "Deploy multi-region Azure topology (VNets, Function Apps primary/DR, Service Bus, Storage, shared Key Vault, Entra reader)."
  type        = bool
  default     = false
}

variable "enable_oci" {
  description = "Deploy OCI topology (VCN, Object Storage Retention, OCI Streaming, Vault key, Read-Only IAM policy)."
  type        = bool
  default     = false
}

variable "enable_kubernetes_and_db" {
  description = "Heavy Enterprise Mode: additionally provisions managed Kubernetes clusters (EKS/GKE/AKS) and managed SQL databases (Cloud SQL/Azure SQL/OCI ADB). Higher cost & 15-30m apply time."
  type        = bool
  default     = false
}

# --- AWS Settings ---
variable "aws_primary_region" {
  type    = string
  default = "us-east-1"
}

variable "aws_secondary_region" {
  type    = string
  default = "us-west-2"
}

# --- GCP Settings ---
variable "gcp_project_id" {
  type    = string
  default = ""
}

variable "gcp_primary_region" {
  type    = string
  default = "us-central1"
}

variable "gcp_secondary_region" {
  type    = string
  default = "us-east1"
}

# --- Azure Settings ---
variable "azure_subscription_id" {
  type    = string
  default = ""
}

variable "azure_primary_location" {
  type    = string
  default = "eastus2"
}

variable "azure_secondary_location" {
  type    = string
  default = "westus2"
}

# --- OCI Settings ---
variable "oci_tenancy_ocid" {
  type    = string
  default = ""
}

variable "oci_compartment_ocid" {
  type    = string
  default = ""
}

variable "oci_region" {
  type    = string
  default = "us-ashburn-1"
}

variable "oci_secondary_region" {
  type    = string
  default = "us-phoenix-1"
}
