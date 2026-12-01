terraform {
  required_version = ">= 1.9.0"
  required_providers {
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "~> 4.10"
    }
    azuread = {
      source  = "hashicorp/azuread"
      version = "~> 3.0"
    }
  }
}

provider "azurerm" {
  features {}
  subscription_id = var.subscription_id
}

data "azurerm_subscription" "current" {}

# Strictly read-only Entra application & Service Principal (NFR-SEC-003: separated from S11 recovery identities)
resource "azuread_application" "uacrf_discovery_ro" {
  display_name = "uacrf-discovery-ro-${var.environment}"
}

resource "azuread_service_principal" "uacrf_discovery_ro" {
  client_id = azuread_application.uacrf_discovery_ro.client_id
}

resource "azurerm_role_assignment" "reader" {
  scope                = data.azurerm_subscription.current.id
  role_definition_name = "Reader"
  principal_id         = azuread_service_principal.uacrf_discovery_ro.object_id
}

resource "azurerm_role_assignment" "monitoring_reader" {
  scope                = data.azurerm_subscription.current.id
  role_definition_name = "Monitoring Reader"
  principal_id         = azuread_service_principal.uacrf_discovery_ro.object_id
}
