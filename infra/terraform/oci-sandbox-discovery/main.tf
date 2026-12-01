terraform {
  required_version = ">= 1.9.0"
  required_providers {
    oci = {
      source  = "oracle/oci"
      version = "~> 6.20"
    }
  }
}

provider "oci" {
  region = var.region
}

# Strictly read-only OCI IAM Group & Policy (NFR-SEC-003: separated from S11 recovery identities)
resource "oci_identity_group" "uacrf_discovery_ro" {
  compartment_id = var.tenancy_ocid
  name           = "uacrf-discovery-ro-${var.environment}"
  description    = "Least-privilege read-only group for UACRF S03 OCI Resource Search, Monitoring, and Audit polling."
}

resource "oci_identity_policy" "uacrf_discovery_ro" {
  compartment_id = var.tenancy_ocid
  name           = "uacrf-discovery-ro-policy-${var.environment}"
  description    = "Read-only inspection of resources, metrics, and audit events for UACRF S03."
  statements = [
    "Allow group ${oci_identity_group.uacrf_discovery_ro.name} to inspect all-resources in tenancy",
    "Allow group ${oci_identity_group.uacrf_discovery_ro.name} to read metrics in tenancy",
    "Allow group ${oci_identity_group.uacrf_discovery_ro.name} to read audit-events in tenancy",
  ]
}
