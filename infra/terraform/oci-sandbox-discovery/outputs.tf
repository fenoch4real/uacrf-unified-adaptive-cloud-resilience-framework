output "discovery_group_id" {
  description = "Read-only OCI IAM group OCID for S03 discovery-service."
  value       = oci_identity_group.uacrf_discovery_ro.id
}

output "discovery_env" {
  value = <<-EOT
    export UACRF_DISCOVERY_OCI_ENABLED=true
    export UACRF_DISCOVERY_OCI_REGION=${var.region}
    export UACRF_DISCOVERY_OCI_TENANCY=${var.tenancy_ocid}
    export UACRF_DISCOVERY_OCI_CONFIG_FILE="$HOME/.oci/config"
  EOT
}
