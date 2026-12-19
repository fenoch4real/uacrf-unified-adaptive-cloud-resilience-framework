output "lab_id" {
  value = local.lab_id
}

output "aws_summary" {
  value = var.enable_aws ? {
    enabled             = true
    account_id          = data.aws_caller_identity.current[0].account_id
    primary_region      = var.aws_primary_region
    secondary_region    = var.aws_secondary_region
    discovery_role_arn  = aws_iam_role.uacrf_lab_ro[0].arn
    external_id         = var.external_id
    shared_kms_arn      = aws_kms_key.shared_settlement_cmk[0].arn
    shared_route53_zone = aws_route53_zone.global_checkout_dns[0].zone_id
    api_endpoint        = aws_apigatewayv2_api.checkout_edge[0].api_endpoint
    primary_bucket      = aws_s3_bucket.primary_ledger[0].bucket
    dr_bucket           = aws_s3_bucket.dr_archive[0].bucket
    orders_queue_url    = aws_sqs_queue.orders_primary[0].url
    orders_dlq_url      = aws_sqs_queue.orders_dlq[0].url
    dynamodb_table      = aws_dynamodb_table.checkout_orders[0].name
    lambda_primary_arn  = aws_lambda_function.checkout_ingress[0].arn
    lambda_dr_arn       = aws_lambda_function.payment_authorizer_dr[0].arn
    ai_agent_arn        = aws_lambda_function.ai_triage_agent[0].arn
  } : null
}

output "gcp_summary" {
  value = var.enable_gcp ? {
    enabled              = true
    project_id           = var.gcp_project_id
    primary_region       = var.gcp_primary_region
    secondary_region     = var.gcp_secondary_region
    discovery_sa_email   = google_service_account.uacrf_lab_ro[0].email
    shared_runtime_sa    = google_service_account.shared_runtime_identity[0].email
    shared_dns_zone      = google_dns_managed_zone.global_payments_dns[0].name
    cloud_run_primary    = google_cloud_run_v2_service.fraud_scorer_primary[0].uri
    cloud_run_dr         = google_cloud_run_v2_service.fraud_scorer_dr[0].uri
    cloud_run_ai         = google_cloud_run_v2_service.ai_concierge[0].uri
    pubsub_topic         = google_pubsub_topic.settlement_events[0].id
    artifacts_bucket     = google_storage_bucket.gcp_artifacts[0].name
  } : null
}

output "azure_summary" {
  value = var.enable_azure ? {
    enabled            = true
    subscription_id    = var.azure_subscription_id
    primary_location   = var.azure_primary_location
    secondary_location = var.azure_secondary_location
    resource_group     = azurerm_resource_group.primary[0].name
    dr_resource_group  = azurerm_resource_group.dr[0].name
    shared_key_vault   = azurerm_key_vault.shared_kv[0].vault_uri
    storage_account    = azurerm_storage_account.claims_store[0].name
    servicebus_ns      = azurerm_servicebus_namespace.claims_bus[0].name
    function_app       = azurerm_linux_function_app.claims_webhook[0].default_hostname
    ai_function_app    = azurerm_linux_function_app.ai_claims_agent[0].default_hostname
    entra_client_id    = azuread_application.uacrf_lab_ro[0].client_id
  } : null
}

output "oci_summary" {
  value = var.enable_oci ? {
    enabled           = true
    tenancy_ocid      = var.oci_tenancy_ocid
    compartment_ocid  = local.oci_comp
    region            = var.oci_region
    vcn_id            = oci_core_vcn.oci_vcn[0].id
    worm_bucket       = oci_objectstorage_bucket.ledger_worm_bucket[0].name
    stream_id         = oci_streaming_stream.ledger_stream[0].id
    ai_stream_id      = oci_streaming_stream.ai_ledger_advisor[0].id
    vault_id          = oci_kms_vault.shared_vault[0].id
    discovery_group   = oci_identity_group.uacrf_lab_ro[0].name
  } : null
}
