output "discovery_client_id" {
  description = "Entra Application (Client) ID for read-only UACRF S03 Azure discovery."
  value       = azuread_application.uacrf_discovery_ro.client_id
}

output "discovery_env" {
  value = <<-EOT
    export UACRF_DISCOVERY_AZURE_ENABLED=true
    export UACRF_DISCOVERY_AZURE_SUB=${var.subscription_id}
    export UACRF_DISCOVERY_AZURE_CLIENT_ID=${azuread_application.uacrf_discovery_ro.client_id}
    # Create a short-lived client secret or OIDC federated credential in Entra ID outside Terraform state.
  EOT
}
