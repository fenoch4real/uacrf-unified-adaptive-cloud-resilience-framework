provider "azurerm" {
  features {}
  subscription_id = var.azure_subscription_id != "" ? var.azure_subscription_id : null
}

provider "azuread" {}

data "azurerm_client_config" "current" {
  count = var.enable_azure ? 1 : 0
}

resource "azurerm_resource_group" "primary" {
  count    = var.enable_azure ? 1 : 0
  name     = "${local.lab_id}-rg-primary"
  location = var.azure_primary_location
  tags     = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

resource "azurerm_resource_group" "dr" {
  count    = var.enable_azure ? 1 : 0
  name     = "${local.lab_id}-rg-dr"
  location = var.azure_secondary_location
  tags     = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

# --- Multi-Region Virtual Networks ---
resource "azurerm_virtual_network" "primary" {
  count               = var.enable_azure ? 1 : 0
  name                = "${local.lab_id}-vnet-primary"
  address_space       = ["10.50.0.0/16"]
  location            = azurerm_resource_group.primary[0].location
  resource_group_name = azurerm_resource_group.primary[0].name
  tags                = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

resource "azurerm_subnet" "primary_app" {
  count                = var.enable_azure ? 1 : 0
  name                 = "app-subnet"
  resource_group_name  = azurerm_resource_group.primary[0].name
  virtual_network_name = azurerm_virtual_network.primary[0].name
  address_prefixes     = ["10.50.1.0/24"]
}

resource "azurerm_virtual_network" "dr" {
  count               = var.enable_azure ? 1 : 0
  name                = "${local.lab_id}-vnet-dr"
  address_space       = ["10.51.0.0/16"]
  location            = azurerm_resource_group.dr[0].location
  resource_group_name = azurerm_resource_group.dr[0].name
  tags                = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

# --- INTENTIONAL P5 SPOF TRAP #5: Single Shared Key Vault Across Both Azure Regions ---
resource "azurerm_key_vault" "shared_kv" {
  count                      = var.enable_azure ? 1 : 0
  name                       = substr(replace("${local.lab_id}kv", "-", ""), 0, 24)
  location                   = azurerm_resource_group.primary[0].location
  resource_group_name        = azurerm_resource_group.primary[0].name
  tenant_id                  = data.azurerm_client_config.current[0].tenant_id
  sku_name                   = "standard"
  soft_delete_retention_days = 7
  purge_protection_enabled   = false
  tags                       = merge(local.common_tags, { "uacrf:service" = "claims-gateway", uacrf_spof_trap = "KMS_KEY" })
}

# --- Azure Storage + Service Bus Messaging + App Service/Functions ---
resource "azurerm_storage_account" "claims_store" {
  count                    = var.enable_azure ? 1 : 0
  name                     = substr(replace("${local.lab_id}sto", "-", ""), 0, 24)
  resource_group_name      = azurerm_resource_group.primary[0].name
  location                 = azurerm_resource_group.primary[0].location
  account_tier             = "Standard"
  account_replication_type = "GRS"
  min_tls_version          = "TLS1_2"
  tags                     = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

resource "azurerm_servicebus_namespace" "claims_bus" {
  count               = var.enable_azure ? 1 : 0
  name                = "${local.lab_id}-sb"
  location            = azurerm_resource_group.primary[0].location
  resource_group_name = azurerm_resource_group.primary[0].name
  sku                 = "Basic"
  tags                = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

resource "azurerm_servicebus_queue" "claims_intake" {
  count        = var.enable_azure ? 1 : 0
  name         = "claims-intake"
  namespace_id = azurerm_servicebus_namespace.claims_bus[0].id
}

resource "azurerm_service_plan" "functions_plan" {
  count               = var.enable_azure ? 1 : 0
  name                = "${local.lab_id}-asp"
  resource_group_name = azurerm_resource_group.primary[0].name
  location            = azurerm_resource_group.primary[0].location
  os_type             = "Linux"
  sku_name            = "Y1"
  tags                = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

resource "azurerm_linux_function_app" "claims_webhook" {
  count                      = var.enable_azure ? 1 : 0
  name                       = "${local.lab_id}-claims-fn"
  resource_group_name        = azurerm_resource_group.primary[0].name
  location                   = azurerm_resource_group.primary[0].location
  storage_account_name       = azurerm_storage_account.claims_store[0].name
  storage_account_access_key = azurerm_storage_account.claims_store[0].primary_access_key
  service_plan_id            = azurerm_service_plan.functions_plan[0].id
  site_config {}
  app_settings = {
    SHARED_KV_URI = azurerm_key_vault.shared_kv[0].vault_uri
  }
  tags = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}

resource "azurerm_linux_function_app" "ai_claims_agent" {
  count                      = var.enable_azure ? 1 : 0
  name                       = "${local.lab_id}-ai-claims-agent"
  resource_group_name        = azurerm_resource_group.primary[0].name
  location                   = azurerm_resource_group.primary[0].location
  storage_account_name       = azurerm_storage_account.claims_store[0].name
  storage_account_access_key = azurerm_storage_account.claims_store[0].primary_access_key
  service_plan_id            = azurerm_service_plan.functions_plan[0].id
  site_config {}
  app_settings = {
    UACRF_WORKLOAD_KIND = "AGENT"
    UACRF_AI_FALLBACK   = "DETERMINISTIC_RULES"
    SHARED_KV_URI       = azurerm_key_vault.shared_kv[0].vault_uri
  }
  tags = merge(local.common_tags, {
    "uacrf:service"       = "ai-claims-agent"
    "uacrf:workload_kind" = "AGENT"
    "uacrf:ai_fallback"   = "deterministic-rules"
  })
}

# --- Strictly Read-Only Entra Discovery Application & Principal (S03) ---
resource "azuread_application" "uacrf_lab_ro" {
  count        = var.enable_azure ? 1 : 0
  display_name = "${local.lab_id}-discovery-ro"
}

resource "azuread_service_principal" "uacrf_lab_ro" {
  count     = var.enable_azure ? 1 : 0
  client_id = azuread_application.uacrf_lab_ro[0].client_id
}

resource "azurerm_role_assignment" "lab_reader" {
  count                = var.enable_azure ? 1 : 0
  scope                = azurerm_resource_group.primary[0].id
  role_definition_name = "Reader"
  principal_id         = azuread_service_principal.uacrf_lab_ro[0].object_id
}

resource "azurerm_role_assignment" "lab_monitoring_reader" {
  count                = var.enable_azure ? 1 : 0
  scope                = azurerm_resource_group.primary[0].id
  role_definition_name = "Monitoring Reader"
  principal_id         = azuread_service_principal.uacrf_lab_ro[0].object_id
}

# --- Optional Heavy Mode: Azure AKS Cluster ---
resource "azurerm_kubernetes_cluster" "claims_aks" {
  count               = var.enable_azure && var.enable_kubernetes_and_db ? 1 : 0
  name                = "${local.lab_id}-aks"
  location            = azurerm_resource_group.primary[0].location
  resource_group_name = azurerm_resource_group.primary[0].name
  dns_prefix          = local.lab_id
  default_node_pool {
    name       = "system"
    node_count = 1
    vm_size    = "Standard_B2s"
  }
  identity {
    type = "SystemAssigned"
  }
  tags = merge(local.common_tags, { "uacrf:service" = "claims-gateway" })
}
