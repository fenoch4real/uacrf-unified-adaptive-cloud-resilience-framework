variable "tenancy_ocid" {
  type        = string
  description = "Target OCI Tenancy OCID for read-only UACRF S03 discovery."
}

variable "region" {
  type        = string
  description = "Primary OCI region for sandbox discovery."
  default     = "us-ashburn-1"
}

variable "environment" {
  type        = string
  description = "Environment label."
  default     = "sandbox"
}
