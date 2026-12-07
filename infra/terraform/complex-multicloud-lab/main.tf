terraform {
  required_version = ">= 1.9.0"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.70"
    }
    google = {
      source  = "hashicorp/google"
      version = "~> 6.10"
    }
    azurerm = {
      source  = "hashicorp/azurerm"
      version = "~> 4.10"
    }
    azuread = {
      source  = "hashicorp/azuread"
      version = "~> 3.0"
    }
    oci = {
      source  = "oracle/oci"
      version = "~> 6.20"
    }
    archive = {
      source  = "hashicorp/archive"
      version = "~> 2.6"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.6"
    }
  }
}

resource "random_id" "lab_suffix" {
  byte_length = 3
}

locals {
  lab_id = lower("${var.lab_prefix}-${random_id.lab_suffix.hex}")
  common_tags = {
    uacrf_lab    = local.lab_id
    environment  = var.environment
    managed_by   = "uacrf-complex-multicloud-lab"
    sector       = var.sector_profile
  }
}
