provider "oci" {
  region = var.oci_region
}

data "oci_objectstorage_namespace" "ns" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = var.oci_compartment_ocid != "" ? var.oci_compartment_ocid : var.oci_tenancy_ocid
}

locals {
  oci_comp = var.oci_compartment_ocid != "" ? var.oci_compartment_ocid : var.oci_tenancy_ocid
}

# --- OCI Networking (VCN + Subnet) ---
resource "oci_core_vcn" "oci_vcn" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = local.oci_comp
  cidr_blocks    = ["10.60.0.0/16"]
  display_name   = "${local.lab_id}-oci-vcn"
  dns_label      = "uacrflab"
  freeform_tags  = { uacrf_service = "ledger-archive", uacrf_lab = local.lab_id }
}

resource "oci_core_subnet" "oci_subnet" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = local.oci_comp
  vcn_id         = oci_core_vcn.oci_vcn[0].id
  cidr_block     = "10.60.1.0/24"
  display_name   = "${local.lab_id}-oci-subnet"
  freeform_tags  = { uacrf_service = "ledger-archive" }
}

# --- OCI Vault & Master Encryption Key (KMS SPOF Surface) ---
resource "oci_kms_vault" "shared_vault" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = local.oci_comp
  display_name   = "${local.lab_id}-oci-vault"
  vault_type     = "DEFAULT"
  freeform_tags  = { uacrf_service = "ledger-archive", uacrf_spof_trap = "KMS_KEY" }
}

resource "oci_kms_key" "shared_master_key" {
  count               = var.enable_oci ? 1 : 0
  compartment_id      = local.oci_comp
  display_name        = "${local.lab_id}-oci-cmk"
  management_endpoint = oci_kms_vault.shared_vault[0].management_endpoint
  key_shape {
    algorithm = "AES"
    length    = 32
  }
  freeform_tags = { uacrf_service = "ledger-archive" }
}

# --- OCI WORM Retention Object Storage Bucket + Retention Rule ---
resource "oci_objectstorage_bucket" "ledger_worm_bucket" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = local.oci_comp
  namespace      = data.oci_objectstorage_namespace.ns[0].namespace
  name           = "${local.lab_id}-oci-worm"
  access_type    = "NoPublicAccess"
  kms_key_id     = oci_kms_key.shared_master_key[0].id
  freeform_tags  = { uacrf_service = "ledger-archive" }

  retention_rules {
    display_name = "uacrf-7d-retention"
    duration {
      time_amount = "7"
      time_unit   = "DAYS"
    }
  }
}

# --- OCI Streaming Event Spine ---
resource "oci_streaming_stream" "ledger_stream" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = local.oci_comp
  name           = "${local.lab_id}-ledger-stream"
  partitions     = 1
  freeform_tags  = { uacrf_service = "ledger-archive" }
}

resource "oci_streaming_stream" "ai_ledger_advisor" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = local.oci_comp
  name           = "${local.lab_id}-ai-ledger-advisor"
  partitions     = 1
  freeform_tags  = { uacrf_service = "ai-ledger-advisor", uacrf_workload_kind = "AGENT", uacrf_ai_fallback = "deterministic-rules" }
}

# --- Strictly Read-Only OCI IAM Group & Policy for UACRF S03 ---
resource "oci_identity_group" "uacrf_lab_ro" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = var.oci_tenancy_ocid
  name           = "${local.lab_id}-discovery-ro"
  description    = "Read-only inspection group for UACRF S03 OCI discovery."
}

resource "oci_identity_policy" "uacrf_lab_ro_policy" {
  count          = var.enable_oci ? 1 : 0
  compartment_id = var.oci_tenancy_ocid
  name           = "${local.lab_id}-discovery-ro-policy"
  description    = "Inspect all resources, metrics, and audit events for UACRF S03."
  statements = [
    "Allow group ${oci_identity_group.uacrf_lab_ro[0].name} to inspect all-resources in tenancy",
    "Allow group ${oci_identity_group.uacrf_lab_ro[0].name} to read metrics in tenancy",
    "Allow group ${oci_identity_group.uacrf_lab_ro[0].name} to read audit-events in tenancy",
  ]
}
