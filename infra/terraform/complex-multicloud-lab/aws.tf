provider "aws" {
  region = var.aws_primary_region
}

provider "aws" {
  alias  = "dr"
  region = var.aws_secondary_region
}

data "aws_caller_identity" "current" {
  count = var.enable_aws ? 1 : 0
}

# --- Inline Lambda Zip Payloads (Zero External Artifacts Required) ---
data "archive_file" "aws_checkout_zip" {
  count       = var.enable_aws ? 1 : 0
  type        = "zip"
  output_path = "${path.module}/.build/checkout-fn.zip"
  source {
    content  = "exports.handler = async (e) => ({ statusCode: 200, body: JSON.stringify({ service: 'checkout-api', status: 'ok', path: e.rawPath || '/' }) });"
    filename = "index.mjs"
  }
}

data "archive_file" "aws_payment_zip" {
  count       = var.enable_aws ? 1 : 0
  type        = "zip"
  output_path = "${path.module}/.build/payment-fn.zip"
  source {
    content  = "exports.handler = async () => ({ statusCode: 200, body: JSON.stringify({ service: 'payments-core', status: 'ok' }) });"
    filename = "index.mjs"
  }
}

data "archive_file" "aws_ai_agent_zip" {
  count       = var.enable_aws ? 1 : 0
  type        = "zip"
  output_path = "${path.module}/.build/ai-agent-fn.zip"
  source {
    content  = "exports.handler = async () => ({ statusCode: 200, body: JSON.stringify({ service: 'ai-triage-agent', workloadKind: 'AGENT', fallbackMode: 'DETERMINISTIC_RULES', status: 'ok' }) });"
    filename = "index.mjs"
  }
}

# --- Multi-Region VPC Networking (Primary + DR) ---
resource "aws_vpc" "primary" {
  count                = var.enable_aws ? 1 : 0
  cidr_block           = "10.40.0.0/16"
  enable_dns_hostnames = true
  enable_dns_support   = true
  tags                 = merge(local.common_tags, { Name = "${local.lab_id}-aws-vpc-primary", uacrf_service = "checkout-api" })
}

resource "aws_subnet" "primary_a" {
  count             = var.enable_aws ? 1 : 0
  vpc_id            = aws_vpc.primary[0].id
  cidr_block        = "10.40.1.0/24"
  availability_zone = "${var.aws_primary_region}a"
  tags              = merge(local.common_tags, { Name = "${local.lab_id}-aws-subnet-a" })
}

resource "aws_subnet" "primary_b" {
  count             = var.enable_aws ? 1 : 0
  vpc_id            = aws_vpc.primary[0].id
  cidr_block        = "10.40.2.0/24"
  availability_zone = "${var.aws_primary_region}b"
  tags              = merge(local.common_tags, { Name = "${local.lab_id}-aws-subnet-b" })
}

resource "aws_vpc" "dr" {
  count                = var.enable_aws ? 1 : 0
  provider             = aws.dr
  cidr_block           = "10.41.0.0/16"
  enable_dns_hostnames = true
  enable_dns_support   = true
  tags                 = merge(local.common_tags, { Name = "${local.lab_id}-aws-vpc-dr", uacrf_service = "checkout-api" })
}

resource "aws_subnet" "dr_a" {
  count             = var.enable_aws ? 1 : 0
  provider          = aws.dr
  vpc_id            = aws_vpc.dr[0].id
  cidr_block        = "10.41.1.0/24"
  availability_zone = "${var.aws_secondary_region}a"
  tags              = merge(local.common_tags, { Name = "${local.lab_id}-aws-dr-subnet-a" })
}

# --- INTENTIONAL P5 SPOF TRAP #1: Single-Region KMS Key Used by Both Primary & DR ---
resource "aws_kms_key" "shared_settlement_cmk" {
  count                   = var.enable_aws ? 1 : 0
  description             = "UACRF Complex Lab Shared CMK (Intentional P5 KMS_KEY SPOF across Primary + DR)"
  deletion_window_in_days = 7
  enable_key_rotation     = true
  tags                    = merge(local.common_tags, { uacrf_service = "payments-core", uacrf_spof_trap = "KMS_KEY" })
}

# --- INTENTIONAL P5 SPOF TRAP #2: Single Authoritative Route53 Zone Routing Both Regions ---
resource "aws_route53_zone" "global_checkout_dns" {
  count = var.enable_aws ? 1 : 0
  name  = "${local.lab_id}.uacrf.internal"
  tags  = merge(local.common_tags, { uacrf_service = "checkout-api", uacrf_spof_trap = "DNS" })
}

# --- WORM S3 Evidence & Ledger Storage (Primary + DR) ---
resource "aws_s3_bucket" "primary_ledger" {
  count               = var.enable_aws ? 1 : 0
  bucket              = "${local.lab_id}-aws-primary-ledger"
  object_lock_enabled = true
  force_destroy       = true
  tags                = merge(local.common_tags, { uacrf_service = "payments-core" })
}

resource "aws_s3_bucket_public_access_block" "primary_ledger_pab" {
  count                   = var.enable_aws ? 1 : 0
  bucket                  = aws_s3_bucket.primary_ledger[0].id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "primary_ledger_kms" {
  count  = var.enable_aws ? 1 : 0
  bucket = aws_s3_bucket.primary_ledger[0].id
  rule {
    apply_server_side_encryption_by_default {
      kms_master_key_id = aws_kms_key.shared_settlement_cmk[0].arn
      sse_algorithm     = "aws:kms"
    }
  }
}

resource "aws_kms_key" "dr_archive_cmk" {
  count                   = var.enable_aws ? 1 : 0
  provider                = aws.dr
  description             = "UACRF Complex Lab DR S3 CMK"
  deletion_window_in_days = 7
  enable_key_rotation     = true
  tags                    = merge(local.common_tags, { uacrf_service = "settlement-worker" })
}

resource "aws_s3_bucket" "dr_archive" {
  count         = var.enable_aws ? 1 : 0
  provider      = aws.dr
  bucket        = "${local.lab_id}-aws-dr-archive"
  force_destroy = true
  tags          = merge(local.common_tags, { uacrf_service = "settlement-worker", kms_spof = aws_kms_key.shared_settlement_cmk[0].arn })
}

resource "aws_s3_bucket_public_access_block" "dr_archive_pab" {
  count                   = var.enable_aws ? 1 : 0
  provider                = aws.dr
  bucket                  = aws_s3_bucket.dr_archive[0].id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "dr_archive_kms" {
  count    = var.enable_aws ? 1 : 0
  provider = aws.dr
  bucket   = aws_s3_bucket.dr_archive[0].id
  rule {
    apply_server_side_encryption_by_default {
      kms_master_key_id = aws_kms_key.dr_archive_cmk[0].arn
      sse_algorithm     = "aws:kms"
    }
  }
}

# --- Queues (DLQ + Primary Order Queue) + DynamoDB Ledger ---
resource "aws_sqs_queue" "orders_dlq" {
  count             = var.enable_aws ? 1 : 0
  name              = "${local.lab_id}-orders-dlq"
  kms_master_key_id = aws_kms_key.shared_settlement_cmk[0].arn
  tags              = merge(local.common_tags, { uacrf_service = "settlement-worker" })
}

resource "aws_sqs_queue" "orders_primary" {
  count             = var.enable_aws ? 1 : 0
  name              = "${local.lab_id}-orders-primary"
  kms_master_key_id = aws_kms_key.shared_settlement_cmk[0].arn
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.orders_dlq[0].arn
    maxReceiveCount     = 3
  })
  tags = merge(local.common_tags, { uacrf_service = "checkout-api" })
}

resource "aws_dynamodb_table" "checkout_orders" {
  count        = var.enable_aws ? 1 : 0
  name         = "${local.lab_id}-checkout-orders"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "order_id"

  attribute {
    name = "order_id"
    type = "S"
  }

  server_side_encryption {
    enabled     = true
    kms_key_arn = aws_kms_key.shared_settlement_cmk[0].arn
  }

  tags = merge(local.common_tags, { uacrf_service = "checkout-api" })
}

# --- Lambda Runtimes + API Gateway v2 ---
resource "aws_iam_role" "lambda_exec" {
  count = var.enable_aws ? 1 : 0
  name  = "${local.lab_id}-lambda-exec"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "lambda.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
  tags = merge(local.common_tags, { uacrf_service = "checkout-api" })
}

resource "aws_iam_role_policy_attachment" "lambda_basic" {
  count      = var.enable_aws ? 1 : 0
  role       = aws_iam_role.lambda_exec[0].name
  policy_arn = "arn:aws:iam::aws:policy/service-role/AWSLambdaBasicExecutionRole"
}

resource "aws_lambda_function" "checkout_ingress" {
  count            = var.enable_aws ? 1 : 0
  function_name    = "${local.lab_id}-checkout-ingress"
  role             = aws_iam_role.lambda_exec[0].arn
  handler          = "index.handler"
  runtime          = "nodejs20.x"
  filename         = data.archive_file.aws_checkout_zip[0].output_path
  source_code_hash = data.archive_file.aws_checkout_zip[0].output_base64sha256
  kms_key_arn      = aws_kms_key.shared_settlement_cmk[0].arn
  environment {
    variables = {
      UACRF_QUEUE_URL = aws_sqs_queue.orders_primary[0].id
      UACRF_TABLE     = aws_dynamodb_table.checkout_orders[0].name
      UACRF_KMS_KEY   = aws_kms_key.shared_settlement_cmk[0].arn
    }
  }
  tags = merge(local.common_tags, { uacrf_service = "checkout-api" })
}

resource "aws_lambda_function" "payment_authorizer_dr" {
  count            = var.enable_aws ? 1 : 0
  provider         = aws.dr
  function_name    = "${local.lab_id}-payment-auth-dr"
  role             = aws_iam_role.lambda_exec[0].arn
  handler          = "index.handler"
  runtime          = "nodejs20.x"
  filename         = data.archive_file.aws_payment_zip[0].output_path
  source_code_hash = data.archive_file.aws_payment_zip[0].output_base64sha256
  environment {
    variables = {
      SHARED_DNS_ZONE = aws_route53_zone.global_checkout_dns[0].name
      SHARED_KMS_ARN  = aws_kms_key.shared_settlement_cmk[0].arn
    }
  }
  tags = merge(local.common_tags, { uacrf_service = "payments-core" })
}

resource "aws_lambda_function" "ai_triage_agent" {
  count            = var.enable_aws ? 1 : 0
  function_name    = "${local.lab_id}-ai-triage-agent"
  role             = aws_iam_role.lambda_exec[0].arn
  handler          = "index.handler"
  runtime          = "nodejs20.x"
  filename         = data.archive_file.aws_ai_agent_zip[0].output_path
  source_code_hash = data.archive_file.aws_ai_agent_zip[0].output_base64sha256
  kms_key_arn      = aws_kms_key.shared_settlement_cmk[0].arn
  environment {
    variables = {
      UACRF_WORKLOAD_KIND = "AGENT"
      UACRF_AI_FALLBACK   = "DETERMINISTIC_RULES"
      UACRF_KMS_KEY       = aws_kms_key.shared_settlement_cmk[0].arn
    }
  }
  tags = merge(local.common_tags, {
    uacrf_service       = "ai-triage-agent"
    uacrf_workload_kind = "AGENT"
    uacrf_ai_fallback   = "deterministic-rules"
  })
}

resource "aws_apigatewayv2_api" "checkout_edge" {
  count         = var.enable_aws ? 1 : 0
  name          = "${local.lab_id}-checkout-edge"
  protocol_type = "HTTP"
  tags          = merge(local.common_tags, { uacrf_service = "checkout-api" })
}

resource "aws_apigatewayv2_integration" "checkout_lambda" {
  count              = var.enable_aws ? 1 : 0
  api_id             = aws_apigatewayv2_api.checkout_edge[0].id
  integration_type   = "AWS_PROXY"
  integration_uri    = aws_lambda_function.checkout_ingress[0].invoke_arn
  payload_format_version = "2.0"
}

resource "aws_apigatewayv2_route" "checkout_default" {
  count     = var.enable_aws ? 1 : 0
  api_id    = aws_apigatewayv2_api.checkout_edge[0].id
  route_key = "GET /health"
  target    = "integrations/${aws_apigatewayv2_integration.checkout_lambda[0].id}"
}

resource "aws_apigatewayv2_stage" "checkout_prod" {
  count       = var.enable_aws ? 1 : 0
  api_id      = aws_apigatewayv2_api.checkout_edge[0].id
  name        = "$default"
  auto_deploy = true
  tags        = merge(local.common_tags, { uacrf_service = "checkout-api" })
}

# --- CloudWatch Logs & Telemetry Alarm for S03 Runtime Polling ---
resource "aws_cloudwatch_log_group" "checkout_logs" {
  count             = var.enable_aws ? 1 : 0
  name              = "/uacrf-lab/${local.lab_id}/checkout-api"
  retention_in_days = 7
  tags              = merge(local.common_tags, { uacrf_service = "checkout-api" })
}

resource "aws_cloudwatch_metric_alarm" "dlq_depth_alarm" {
  count               = var.enable_aws ? 1 : 0
  alarm_name          = "${local.lab_id}-orders-dlq-visible"
  comparison_operator = "GreaterThanOrEqualToThreshold"
  evaluation_periods  = 1
  metric_name         = "ApproximateNumberOfMessagesVisible"
  namespace           = "AWS/SQS"
  period              = 60
  statistic           = "Maximum"
  threshold           = 5
  dimensions = {
    QueueName = aws_sqs_queue.orders_dlq[0].name
  }
  tags = merge(local.common_tags, { uacrf_service = "settlement-worker" })
}

# --- Strictly Read-Only UACRF S03 Discovery IAM Role (NFR-SEC-003) ---
resource "aws_iam_role" "uacrf_lab_ro" {
  count       = var.enable_aws ? 1 : 0
  name        = "${local.lab_id}-discovery-ro"
  description = "Least-privilege read-only IAM role for UACRF S03 discovery across AWS lab resources."
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { AWS = "arn:aws:iam::${data.aws_caller_identity.current[0].account_id}:root" }
      Action    = "sts:AssumeRole"
      Condition = { StringEquals = { "sts:ExternalId" = var.external_id } }
    }]
  })
  tags = merge(local.common_tags, { uacrf_service = "uacrf-control-ro" })
}

resource "aws_iam_role_policy_attachment" "uacrf_lab_ro_policies" {
  for_each = var.enable_aws ? toset([
    "arn:aws:iam::aws:policy/AWSResourceExplorerReadOnlyAccess",
    "arn:aws:iam::aws:policy/CloudWatchReadOnlyAccess",
    "arn:aws:iam::aws:policy/CloudWatchLogsReadOnlyAccess",
    "arn:aws:iam::aws:policy/job-function/ViewOnlyAccess"
  ]) : toset([])
  role       = aws_iam_role.uacrf_lab_ro[0].name
  policy_arn = each.value
}

# --- Optional Heavy Mode: EKS Control Plane (when enable_kubernetes_and_db = true) ---
resource "aws_iam_role" "eks_cluster" {
  count = var.enable_aws && var.enable_kubernetes_and_db ? 1 : 0
  name  = "${local.lab_id}-eks-role"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "eks.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
  tags = local.common_tags
}

resource "aws_iam_role_policy_attachment" "eks_cluster_policy" {
  count      = var.enable_aws && var.enable_kubernetes_and_db ? 1 : 0
  role       = aws_iam_role.eks_cluster[0].name
  policy_arn = "arn:aws:iam::aws:policy/AmazonEKSClusterPolicy"
}

resource "aws_eks_cluster" "checkout_cluster" {
  count    = var.enable_aws && var.enable_kubernetes_and_db ? 1 : 0
  name     = "${local.lab_id}-eks"
  role_arn = aws_iam_role.eks_cluster[0].arn
  vpc_config {
    subnet_ids = [aws_subnet.primary_a[0].id, aws_subnet.primary_b[0].id]
  }
  tags       = merge(local.common_tags, { uacrf_service = "checkout-api" })
  depends_on = [aws_iam_role_policy_attachment.eks_cluster_policy]
}
