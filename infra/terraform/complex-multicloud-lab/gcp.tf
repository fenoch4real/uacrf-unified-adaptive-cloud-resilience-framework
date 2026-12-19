provider "google" {
  project = var.gcp_project_id != "" ? var.gcp_project_id : null
  region  = var.gcp_primary_region
}

locals {
  gcp_apis = var.enable_gcp ? toset(concat([
    "cloudasset.googleapis.com",
    "monitoring.googleapis.com",
    "logging.googleapis.com",
    "cloudresourcemanager.googleapis.com",
    "run.googleapis.com",
    "pubsub.googleapis.com",
    "dns.googleapis.com",
  ], var.enable_kubernetes_and_db ? ["container.googleapis.com", "sqladmin.googleapis.com"] : [])) : toset([])
}

resource "google_project_service" "lab_apis" {
  for_each           = local.gcp_apis
  project            = var.gcp_project_id
  service            = each.value
  disable_on_destroy = false
}

# --- INTENTIONAL P5 SPOF TRAP #3 (IDP): Single Shared Runtime SA Across Primary & DR Cloud Run ---
resource "google_service_account" "shared_runtime_identity" {
  count        = var.enable_gcp ? 1 : 0
  project      = var.gcp_project_id
  account_id   = "${trimsuffix(substr(local.lab_id, 0, 18), "-")}-shared-sa"
  display_name = "UACRF Lab Shared Runtime Identity (Intentional P5 IDP SPOF)"
  depends_on   = [google_project_service.lab_apis]
}

# --- INTENTIONAL P5 SPOF TRAP #4 (DNS): Single Cloud DNS Managed Zone ---
resource "google_dns_managed_zone" "global_payments_dns" {
  count      = var.enable_gcp ? 1 : 0
  project    = var.gcp_project_id
  name       = "${local.lab_id}-gcp-dns"
  dns_name   = "${local.lab_id}.gcp.uacrf.internal."
  visibility = "private"
  labels     = { uacrf_service = "payments-core", uacrf_spof_trap = "dns" }
  depends_on = [google_project_service.lab_apis]
}

# --- GCS Evidence / Staging Bucket ---
resource "google_storage_bucket" "gcp_artifacts" {
  count                       = var.enable_gcp ? 1 : 0
  project                     = var.gcp_project_id
  name                        = "${local.lab_id}-gcp-artifacts"
  location                    = "US"
  uniform_bucket_level_access = true
  force_destroy               = true
  labels                      = { uacrf_service = "settlement-worker" }
}

# --- Pub/Sub Event Spine + DLQ ---
resource "google_pubsub_topic" "settlement_dlq" {
  count      = var.enable_gcp ? 1 : 0
  project    = var.gcp_project_id
  name       = "${local.lab_id}-settlement-dlq"
  labels     = { uacrf_service = "settlement-worker" }
  depends_on = [google_project_service.lab_apis]
}

resource "google_pubsub_topic" "settlement_events" {
  count      = var.enable_gcp ? 1 : 0
  project    = var.gcp_project_id
  name       = "${local.lab_id}-settlement-events"
  labels     = { uacrf_service = "payments-core" }
  depends_on = [google_project_service.lab_apis]
}

resource "google_pubsub_subscription" "settlement_sub" {
  count   = var.enable_gcp ? 1 : 0
  project = var.gcp_project_id
  name    = "${local.lab_id}-settlement-sub"
  topic   = google_pubsub_topic.settlement_events[0].id
  dead_letter_policy {
    dead_letter_topic     = google_pubsub_topic.settlement_dlq[0].id
    max_delivery_attempts = 5
  }
  labels = { uacrf_service = "settlement-worker" }
}

# --- Multi-Region Cloud Run v2 Services (Primary + DR + AI Concierge Stub) ---
resource "google_cloud_run_v2_service" "fraud_scorer_primary" {
  count    = var.enable_gcp ? 1 : 0
  project  = var.gcp_project_id
  name     = "${local.lab_id}-fraud-scorer"
  location = var.gcp_primary_region
  labels   = { uacrf_service = "payments-core", uacrf_layer = "app" }

  template {
    service_account = google_service_account.shared_runtime_identity[0].email
    containers {
      image = "us-docker.pkg.dev/cloudrun/container/hello"
      env {
        name  = "UACRF_PUBSUB_TOPIC"
        value = google_pubsub_topic.settlement_events[0].id
      }
      env {
        name  = "UACRF_SHARED_DNS"
        value = google_dns_managed_zone.global_payments_dns[0].dns_name
      }
    }
  }
  depends_on = [google_project_service.lab_apis]
}

resource "google_cloud_run_v2_service" "fraud_scorer_dr" {
  count    = var.enable_gcp ? 1 : 0
  project  = var.gcp_project_id
  name     = "${local.lab_id}-fraud-scorer-dr"
  location = var.gcp_secondary_region
  labels   = { uacrf_service = "payments-core", uacrf_layer = "dr" }

  template {
    service_account = google_service_account.shared_runtime_identity[0].email
    containers {
      image = "us-docker.pkg.dev/cloudrun/container/hello"
    }
  }
  depends_on = [google_project_service.lab_apis]
}

resource "google_cloud_run_v2_service" "ai_concierge" {
  count    = var.enable_gcp ? 1 : 0
  project  = var.gcp_project_id
  name     = "${local.lab_id}-ai-concierge"
  location = var.gcp_primary_region
  labels   = { uacrf_service = "ai-concierge", uacrf_layer = "ai", uacrf_workload_kind = "AGENT", uacrf_ai_fallback = "deterministic-rules" }

  template {
    service_account = google_service_account.shared_runtime_identity[0].email
    containers {
      image = "us-docker.pkg.dev/cloudrun/container/hello"
    }
  }
  depends_on = [google_project_service.lab_apis]
}

# --- Read-Only Discovery Service Account for UACRF S03 ---
resource "google_service_account" "uacrf_lab_ro" {
  count        = var.enable_gcp ? 1 : 0
  project      = var.gcp_project_id
  account_id   = "${trimsuffix(substr(local.lab_id, 0, 24), "-")}-ro"
  display_name = "UACRF Read-Only Cloud Discovery (Complex Lab)"
  depends_on   = [google_project_service.lab_apis]
}

resource "google_project_iam_member" "uacrf_lab_ro_roles" {
  for_each = var.enable_gcp ? toset([
    "roles/cloudasset.viewer",
    "roles/monitoring.viewer",
    "roles/logging.viewer",
    "roles/browser"
  ]) : toset([])
  project = var.gcp_project_id
  role    = each.value
  member  = "serviceAccount:${google_service_account.uacrf_lab_ro[0].email}"
}

# --- Optional Heavy Mode: GKE Autopilot + Cloud SQL Postgres ---
resource "google_container_cluster" "gcp_gke_autopilot" {
  count            = var.enable_gcp && var.enable_kubernetes_and_db ? 1 : 0
  project          = var.gcp_project_id
  name             = "${local.lab_id}-gke"
  location         = var.gcp_primary_region
  enable_autopilot = true
  resource_labels  = { uacrf_service = "payments-core" }
  depends_on       = [google_project_service.lab_apis]
}

resource "google_sql_database_instance" "gcp_pg" {
  count               = var.enable_gcp && var.enable_kubernetes_and_db ? 1 : 0
  project             = var.gcp_project_id
  name                = "${local.lab_id}-pg"
  database_version    = "POSTGRES_16"
  region              = var.gcp_primary_region
  deletion_protection = false
  settings {
    tier        = "db-f1-micro"
    user_labels = { uacrf_service = "payments-core" }
  }
  depends_on = [google_project_service.lab_apis]
}
