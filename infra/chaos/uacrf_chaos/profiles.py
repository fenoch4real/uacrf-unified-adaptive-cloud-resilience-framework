from __future__ import annotations

from dataclasses import dataclass


@dataclass(frozen=True)
class CaseStudyProfile:
    """Canonical multi-cloud commerce case study topology & fault mapping."""

    key: str
    title: str
    reference_repo: str
    cloud_provider: str
    services: tuple[str, ...]
    data_stores: tuple[str, ...]
    shared_fate_traps: tuple[str, ...]
    compliance_tags: tuple[str, ...]
    primary_slo_target_pct: float
    default_sector: str


CASE_STUDIES: dict[str, CaseStudyProfile] = {
    "northstar": CaseStudyProfile(
        key="northstar",
        title="Northstar Checkout (UACRF Baseline)",
        reference_repo="uacrf-canonical-sample-local",
        cloud_provider="MULTI_CLOUD",
        services=("checkout-svc", "payment-api", "catalog-svc"),
        data_stores=("postgres-orders", "neo4j-graph"),
        shared_fate_traps=("KMS_KEY:shared-root-key", "IDP:single-oidc-issuer", "DNS:primary-zone"),
        compliance_tags=("DORA", "SOC2", "PCI_DSS", "ISO27001"),
        primary_slo_target_pct=99.9,
        default_sector="FINANCIAL_SERVICES",
    ),
    "aws-retail": CaseStudyProfile(
        key="aws-retail",
        title="AWS Retail Store Sample App",
        reference_repo="aws-containers/retail-store-sample-app",
        cloud_provider="AWS",
        services=("retail-ui", "checkout", "orders", "carts", "catalog"),
        data_stores=("rds-postgres-orders", "dynamodb-carts", "rabbitmq-events", "mysql-catalog"),
        shared_fate_traps=("KMS_KEY:arn:aws:kms:us-east-1:key/retail-master", "ZONE:us-east-1a"),
        compliance_tags=("SOC2", "PCI_DSS", "ISO27001"),
        primary_slo_target_pct=99.95,
        default_sector="FINANCIAL_SERVICES",
    ),
    "gcp-boutique": CaseStudyProfile(
        key="gcp-boutique",
        title="Google Cloud Online Boutique",
        reference_repo="GoogleCloudPlatform/microservices-demo",
        cloud_provider="GCP",
        services=(
            "frontend",
            "checkoutservice",
            "cartservice",
            "paymentservice",
            "currencyservice",
            "recommendationservice-ai",
        ),
        data_stores=("redis-cart", "cloud-sql-orders", "vertex-recommender"),
        shared_fate_traps=("AI_VENDOR:vertex-shared-quota", "REGION:us-central1"),
        compliance_tags=("SOC2", "ISO42001", "ISO27001"),
        primary_slo_target_pct=99.9,
        default_sector="FINANCIAL_SERVICES",
    ),
    "azure-store": CaseStudyProfile(
        key="azure-store",
        title="Azure AKS Store Demo",
        reference_repo="Azure-Samples/aks-store-demo",
        cloud_provider="AZURE",
        services=("store-front", "order-service", "makeline-service", "product-service"),
        data_stores=("azure-cosmos-db", "azure-service-bus", "azure-openai-endpoint"),
        shared_fate_traps=("IDP:entra-single-tenant", "DATA_STORE:cosmos-single-write-region"),
        compliance_tags=("SOC2", "ISO27001", "ISO22301", "GDPR"),
        primary_slo_target_pct=99.9,
        default_sector="TELECOMMUNICATIONS",
    ),
    "oci-cloud": CaseStudyProfile(
        key="oci-cloud",
        title="OCI Enterprise Cloud Native",
        reference_repo="oracle-samples/oci-cloud-native-sandbox",
        cloud_provider="OCI",
        services=("oke-api-gateway", "oci-orders-svc", "oci-payment-adapter", "oci-vault-kms"),
        data_stores=("adb-autonomous-tx", "oci-streaming-oss", "oci-object-storage"),
        shared_fate_traps=("KMS_KEY:ocid1.key.oc1.phx.master", "REGION:us-sanjose-1"),
        compliance_tags=("DORA", "SOC2", "ISO27001", "FEDRAMP"),
        primary_slo_target_pct=99.95,
        default_sector="FINANCIAL_SERVICES",
    ),
}


def get_case_study(key: str) -> CaseStudyProfile:
    normalized = (key or "northstar").strip().lower()
    if normalized not in CASE_STUDIES:
        raise ValueError(f"Unknown case study '{key}'. Expected one of: {tuple(CASE_STUDIES.keys())}")
    return CASE_STUDIES[normalized]
