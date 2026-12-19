from __future__ import annotations

from dataclasses import dataclass
from typing import Any


@dataclass(frozen=True)
class CaseStudyProfile:
    """Canonical multi-cloud commerce case study or Terraform lab topology & fault mapping."""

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
    category: str = "sample"
    summary: str | None = None
    initial_sli_pct: float = 99.6
    connectors: tuple[dict[str, Any], ...] = ()
    node_defs: tuple[dict[str, str], ...] = ()
    edge_defs: tuple[tuple[str, str, str], ...] = ()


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


TERRAFORM_PROFILES: dict[str, CaseStudyProfile] = {
    "tf-lab-all": CaseStudyProfile(
        key="tf-lab-all",
        title="Terraform 4-Cloud Complex Lab",
        reference_repo="infra/terraform/complex-multicloud-lab",
        cloud_provider="MULTI_CLOUD",
        category="terraform",
        summary="Full AWS + GCP + Azure + OCI multi-cloud mesh (19 nodes, shared-fate SPOFs, normalized AI agents, K8s/DB).",
        services=(
            "aws-eks-checkout",
            "gcp-gke-payment",
            "azure-aks-catalog",
            "oci-oke-gateway",
            "global-dns-anycast",
            "global-kafka-events",
        ),
        data_stores=(
            "aws-rds-orders",
            "aws-dynamodb-carts",
            "aws-kms-root",
            "gcp-cloudsql-ledger",
            "gcp-vertex-fraud-ai",
            "gcp-kms-payments",
            "azure-cosmos-inventory",
            "azure-entra-idp",
            "oci-adb-settlement",
            "oci-vault-master",
        ),
        shared_fate_traps=("KMS_KEY:aws-kms-root", "IDP:azure-entra-idp", "DNS:global-dns-anycast"),
        compliance_tags=("DORA", "SOC2", "PCI_DSS", "ISO27001", "ISO42001"),
        primary_slo_target_pct=99.95,
        default_sector="FINANCIAL_SERVICES",
        initial_sli_pct=99.6,
        connectors=(
            {
                "connectionName": "tf-lab-aws-staging",
                "provider": "AWS",
                "externalAccountId": "111122223333",
                "telemetrySource": "CloudWatch + EKS OTel",
                "regions": "us-east-1,us-west-2",
            },
            {
                "connectionName": "tf-lab-gcp-staging",
                "provider": "GCP",
                "externalAccountId": "uacrf-tf-gcp-staging",
                "telemetrySource": "Cloud Monitoring + GKE",
                "regions": "us-central1",
            },
            {
                "connectionName": "tf-lab-azure-staging",
                "provider": "AZURE",
                "externalAccountId": "sub-uacrf-tf-staging",
                "telemetrySource": "Azure Monitor + AKS",
                "regions": "eastus2",
            },
            {
                "connectionName": "tf-lab-oci-staging",
                "provider": "OCI",
                "externalAccountId": "ocid1.tenancy.oc1..tflab",
                "telemetrySource": "OCI Telemetry + OKE",
                "regions": "us-sanjose-1",
            },
        ),
        node_defs=(
            {"id": "global-dns-anycast", "name": "Global Anycast DNS", "domain": "MULTI_CLOUD", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "aws-eks-checkout", "name": "AWS EKS Checkout", "domain": "AWS", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "aws-rds-orders", "name": "AWS RDS Orders", "domain": "AWS", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "aws-dynamodb-carts", "name": "AWS DynamoDB Carts", "domain": "AWS", "criticality": "P2", "kind": "CONVENTIONAL"},
            {"id": "aws-kms-root", "name": "AWS KMS Root Key", "domain": "AWS", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "aws-ai-triage-agent", "name": "AWS AI Triage Agent", "domain": "AWS", "criticality": "P2", "kind": "AGENT"},
            {"id": "gcp-gke-payment", "name": "GCP GKE Payment", "domain": "GCP", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "gcp-cloudsql-ledger", "name": "GCP CloudSQL Ledger", "domain": "GCP", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "gcp-vertex-fraud-ai", "name": "GCP Vertex Fraud AI", "domain": "GCP", "criticality": "P2", "kind": "AGENT"},
            {"id": "gcp-kms-payments", "name": "GCP KMS Payments", "domain": "GCP", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "azure-aks-catalog", "name": "Azure AKS Catalog", "domain": "AZURE", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "azure-cosmos-inventory", "name": "Azure Cosmos Inventory", "domain": "AZURE", "criticality": "P2", "kind": "CONVENTIONAL"},
            {"id": "azure-ai-claims-agent", "name": "Azure AI Claims Agent", "domain": "AZURE", "criticality": "P2", "kind": "AGENT"},
            {"id": "azure-entra-idp", "name": "Azure Entra IdP", "domain": "AZURE", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "oci-oke-gateway", "name": "OCI OKE Gateway", "domain": "OCI", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "oci-adb-settlement", "name": "OCI ADB Settlement", "domain": "OCI", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "oci-ai-ledger-advisor", "name": "OCI AI Ledger Advisor", "domain": "OCI", "criticality": "P2", "kind": "AGENT"},
            {"id": "oci-vault-master", "name": "OCI Vault Master", "domain": "OCI", "criticality": "P1", "kind": "CONVENTIONAL"},
            {"id": "global-kafka-events", "name": "Global Kafka Mesh", "domain": "MULTI_CLOUD", "criticality": "P2", "kind": "CONVENTIONAL"},
        ),
        edge_defs=(
            ("global-dns-anycast", "aws-eks-checkout", "ROUTES_TO"),
            ("global-dns-anycast", "oci-oke-gateway", "ROUTES_TO"),
            ("aws-eks-checkout", "gcp-gke-payment", "CALLS"),
            ("aws-eks-checkout", "azure-aks-catalog", "CALLS"),
            ("aws-eks-checkout", "aws-rds-orders", "WRITES_TO"),
            ("aws-eks-checkout", "aws-dynamodb-carts", "READS_FROM"),
            ("aws-eks-checkout", "aws-ai-triage-agent", "USES_MODEL"),
            ("aws-eks-checkout", "global-kafka-events", "PUBLISHES_TO"),
            ("aws-rds-orders", "aws-kms-root", "USES_KEY"),
            ("gcp-gke-payment", "gcp-cloudsql-ledger", "WRITES_TO"),
            ("gcp-gke-payment", "gcp-vertex-fraud-ai", "USES_MODEL"),
            ("gcp-gke-payment", "aws-kms-root", "USES_KEY"),
            ("gcp-cloudsql-ledger", "gcp-kms-payments", "USES_KEY"),
            ("azure-aks-catalog", "azure-cosmos-inventory", "READS_FROM"),
            ("azure-aks-catalog", "azure-ai-claims-agent", "USES_MODEL"),
            ("azure-aks-catalog", "azure-entra-idp", "USES_IDENTITY"),
            ("aws-eks-checkout", "azure-entra-idp", "USES_IDENTITY"),
            ("oci-oke-gateway", "oci-adb-settlement", "WRITES_TO"),
            ("oci-oke-gateway", "oci-ai-ledger-advisor", "USES_MODEL"),
            ("oci-adb-settlement", "oci-vault-master", "USES_KEY"),
            ("oci-oke-gateway", "gcp-gke-payment", "FALLBACK_TO"),
        ),
    ),
    "tf-lab-aws": CaseStudyProfile(
        key="tf-lab-aws",
        title="Terraform AWS Core Stack",
        reference_repo="infra/terraform/complex-multicloud-lab/aws",
        cloud_provider="AWS",
        category="terraform",
        summary="EKS Checkout + RDS Orders + DynamoDB Carts + AI Triage Agent + KMS Root.",
        services=("aws-eks-checkout", "aws-api-edge", "aws-ai-triage-agent"),
        data_stores=("aws-rds-orders", "aws-dynamodb-carts", "aws-kms-root"),
        shared_fate_traps=("KMS_KEY:aws-kms-root",),
        compliance_tags=("SOC2", "PCI_DSS", "ISO27001", "ISO42001"),
        primary_slo_target_pct=99.95,
        default_sector="FINANCIAL_SERVICES",
        initial_sli_pct=99.7,
        connectors=(
            {
                "connectionName": "tf-lab-aws-staging",
                "provider": "AWS",
                "externalAccountId": "111122223333",
                "telemetrySource": "CloudWatch + EKS OTel",
                "regions": "us-east-1,us-west-2",
            },
        ),
    ),
    "tf-lab-gcp": CaseStudyProfile(
        key="tf-lab-gcp",
        title="Terraform GCP Payment & AI Stack",
        reference_repo="infra/terraform/complex-multicloud-lab/gcp",
        cloud_provider="GCP",
        category="terraform",
        summary="GKE Payment + CloudSQL Ledger + Vertex Fraud AI + Cloud KMS.",
        services=("gcp-gke-payment", "gcp-vertex-fraud-ai"),
        data_stores=("gcp-cloudsql-ledger", "gcp-kms-payments"),
        shared_fate_traps=("AI_VENDOR:vertex-shared-quota", "KMS_KEY:gcp-kms-payments"),
        compliance_tags=("SOC2", "ISO42001", "ISO27001"),
        primary_slo_target_pct=99.9,
        default_sector="FINANCIAL_SERVICES",
        initial_sli_pct=99.6,
        connectors=(
            {
                "connectionName": "tf-lab-gcp-staging",
                "provider": "GCP",
                "externalAccountId": "uacrf-tf-gcp-staging",
                "telemetrySource": "Cloud Monitoring + GKE",
                "regions": "us-central1",
            },
        ),
    ),
    "tf-lab-azure": CaseStudyProfile(
        key="tf-lab-azure",
        title="Terraform Azure Catalog & Identity",
        reference_repo="infra/terraform/complex-multicloud-lab/azure",
        cloud_provider="AZURE",
        category="terraform",
        summary="AKS Catalog + Cosmos Inventory + AI Claims Agent + Entra IdP.",
        services=("azure-aks-catalog", "azure-apim-edge", "azure-ai-claims-agent"),
        data_stores=("azure-cosmos-inventory", "azure-entra-idp"),
        shared_fate_traps=("IDP:azure-entra-idp",),
        compliance_tags=("SOC2", "ISO27001", "GDPR", "ISO42001"),
        primary_slo_target_pct=99.9,
        default_sector="FINANCIAL_SERVICES",
        initial_sli_pct=99.7,
        connectors=(
            {
                "connectionName": "tf-lab-azure-staging",
                "provider": "AZURE",
                "externalAccountId": "sub-uacrf-tf-staging",
                "telemetrySource": "Azure Monitor + AKS",
                "regions": "eastus2",
            },
        ),
    ),
    "tf-lab-oci": CaseStudyProfile(
        key="tf-lab-oci",
        title="Terraform OCI Gateway & Vault",
        reference_repo="infra/terraform/complex-multicloud-lab/oci",
        cloud_provider="OCI",
        category="terraform",
        summary="OKE Gateway + Autonomous DB + AI Ledger Advisor + OCI Vault KMS.",
        services=("oci-oke-gateway", "oci-api-routing", "oci-ai-ledger-advisor"),
        data_stores=("oci-adb-settlement", "oci-vault-master"),
        shared_fate_traps=("KMS_KEY:oci-vault-master",),
        compliance_tags=("DORA", "SOC2", "FEDRAMP", "ISO42001"),
        primary_slo_target_pct=99.95,
        default_sector="FINANCIAL_SERVICES",
        initial_sli_pct=99.7,
        connectors=(
            {
                "connectionName": "tf-lab-oci-staging",
                "provider": "OCI",
                "externalAccountId": "ocid1.tenancy.oc1..tflab",
                "telemetrySource": "OCI Telemetry + OKE",
                "regions": "us-sanjose-1",
            },
        ),
    ),
}

ALL_PROFILES: dict[str, CaseStudyProfile] = {**CASE_STUDIES, **TERRAFORM_PROFILES}


def build_custom_terraform_profile(
    *,
    aws: bool = True,
    gcp: bool = True,
    azure: bool = True,
    oci: bool = False,
    k8s_db: bool = True,
    shared_kms: bool = True,
    shared_idp: bool = True,
    shared_dns: bool = False,
    initial_sli_pct: float = 99.6,
) -> CaseStudyProfile:
    """Synthesize a custom Terraform topology + shared-fate profile for Chaos Sandbox testing."""
    if not any([aws, gcp, azure, oci]):
        aws = True

    services: list[str] = []
    stores: list[str] = []
    connectors: list[dict[str, Any]] = []
    nodes: list[dict[str, str]] = []
    edges: list[tuple[str, str, str]] = []
    providers: list[str] = []

    if shared_dns:
        services.append("global-dns-anycast")
        nodes.append({"id": "global-dns-anycast", "name": "Global Shared DNS", "domain": "MULTI_CLOUD", "criticality": "P1", "kind": "CONVENTIONAL"})

    if aws:
        providers.append("AWS")
        services.append("aws-eks-checkout")
        nodes.append({"id": "aws-eks-checkout", "name": "AWS EKS Checkout", "domain": "AWS", "criticality": "P1", "kind": "CONVENTIONAL"})
        connectors.append(
            {
                "connectionName": "tf-custom-aws",
                "provider": "AWS",
                "externalAccountId": "111122223333",
                "telemetrySource": "CloudWatch + EKS OTel",
                "regions": "us-east-1,us-west-2",
            }
        )
        if k8s_db:
            stores.extend(["aws-rds-orders", "aws-dynamodb-carts", "aws-ai-triage-agent"])
            nodes.append({"id": "aws-rds-orders", "name": "AWS RDS Orders", "domain": "AWS", "criticality": "P1", "kind": "CONVENTIONAL"})
            nodes.append({"id": "aws-dynamodb-carts", "name": "AWS DynamoDB Carts", "domain": "AWS", "criticality": "P2", "kind": "CONVENTIONAL"})
            nodes.append({"id": "aws-ai-triage-agent", "name": "AWS AI Triage Agent", "domain": "AWS", "criticality": "P2", "kind": "AGENT"})
            edges.append(("aws-eks-checkout", "aws-rds-orders", "WRITES_TO"))
            edges.append(("aws-eks-checkout", "aws-dynamodb-carts", "READS_FROM"))
            edges.append(("aws-eks-checkout", "aws-ai-triage-agent", "USES_MODEL"))

    if gcp:
        providers.append("GCP")
        services.append("gcp-gke-payment")
        nodes.append({"id": "gcp-gke-payment", "name": "GCP GKE Payment", "domain": "GCP", "criticality": "P1", "kind": "CONVENTIONAL"})
        connectors.append(
            {
                "connectionName": "tf-custom-gcp",
                "provider": "GCP",
                "externalAccountId": "uacrf-custom-gcp",
                "telemetrySource": "Cloud Monitoring + GKE",
                "regions": "us-central1",
            }
        )
        if k8s_db:
            stores.extend(["gcp-cloudsql-ledger", "gcp-vertex-fraud-ai"])
            nodes.append({"id": "gcp-cloudsql-ledger", "name": "GCP CloudSQL Ledger", "domain": "GCP", "criticality": "P1", "kind": "CONVENTIONAL"})
            nodes.append({"id": "gcp-vertex-fraud-ai", "name": "GCP Vertex Fraud AI", "domain": "GCP", "criticality": "P2", "kind": "AGENT"})
            edges.append(("gcp-gke-payment", "gcp-cloudsql-ledger", "WRITES_TO"))
            edges.append(("gcp-gke-payment", "gcp-vertex-fraud-ai", "USES_MODEL"))

    if azure:
        providers.append("AZURE")
        services.append("azure-aks-catalog")
        nodes.append({"id": "azure-aks-catalog", "name": "Azure AKS Catalog", "domain": "AZURE", "criticality": "P1", "kind": "CONVENTIONAL"})
        connectors.append(
            {
                "connectionName": "tf-custom-azure",
                "provider": "AZURE",
                "externalAccountId": "sub-uacrf-custom",
                "telemetrySource": "Azure Monitor + AKS",
                "regions": "eastus2",
            }
        )
        if k8s_db:
            stores.extend(["azure-cosmos-inventory", "azure-ai-claims-agent"])
            nodes.append({"id": "azure-cosmos-inventory", "name": "Azure Cosmos Inventory", "domain": "AZURE", "criticality": "P2", "kind": "CONVENTIONAL"})
            nodes.append({"id": "azure-ai-claims-agent", "name": "Azure AI Claims Agent", "domain": "AZURE", "criticality": "P2", "kind": "AGENT"})
            edges.append(("azure-aks-catalog", "azure-cosmos-inventory", "READS_FROM"))
            edges.append(("azure-aks-catalog", "azure-ai-claims-agent", "USES_MODEL"))

    if oci:
        providers.append("OCI")
        services.append("oci-oke-gateway")
        nodes.append({"id": "oci-oke-gateway", "name": "OCI OKE Gateway", "domain": "OCI", "criticality": "P1", "kind": "CONVENTIONAL"})
        connectors.append(
            {
                "connectionName": "tf-custom-oci",
                "provider": "OCI",
                "externalAccountId": "ocid1.tenancy.oc1..custom",
                "telemetrySource": "OCI Telemetry + OKE",
                "regions": "us-sanjose-1",
            }
        )
        if k8s_db:
            stores.extend(["oci-adb-settlement", "oci-ai-ledger-advisor"])
            nodes.append({"id": "oci-adb-settlement", "name": "OCI ADB Settlement", "domain": "OCI", "criticality": "P1", "kind": "CONVENTIONAL"})
            nodes.append({"id": "oci-ai-ledger-advisor", "name": "OCI AI Ledger Advisor", "domain": "OCI", "criticality": "P2", "kind": "AGENT"})
            edges.append(("oci-oke-gateway", "oci-adb-settlement", "WRITES_TO"))
            edges.append(("oci-oke-gateway", "oci-ai-ledger-advisor", "USES_MODEL"))

    # Wire primary service chain
    chain = [s for s in services if s != "global-dns-anycast"]
    for idx in range(len(chain) - 1):
        edges.append((chain[idx], chain[idx + 1], "CALLS"))
    if shared_dns and chain:
        for svc in chain[:2]:
            edges.append(("global-dns-anycast", svc, "ROUTES_TO"))

    traps: list[str] = []
    if shared_kms:
        stores.append("shared-root-kms")
        nodes.append({"id": "shared-root-kms", "name": "Shared Root KMS", "domain": providers[0], "criticality": "P1", "kind": "CONVENTIONAL"})
        traps.append("KMS_KEY:shared-root-kms")
        for svc in chain:
            edges.append((svc, "shared-root-kms", "USES_KEY"))

    if shared_idp:
        stores.append("shared-enterprise-idp")
        nodes.append({"id": "shared-enterprise-idp", "name": "Shared Enterprise IdP", "domain": providers[0], "criticality": "P1", "kind": "CONVENTIONAL"})
        traps.append("IDP:shared-enterprise-idp")
        for svc in chain:
            edges.append((svc, "shared-enterprise-idp", "USES_IDENTITY"))

    if shared_dns:
        traps.append("DNS:global-dns-anycast")

    cloud_label = providers[0] if len(providers) == 1 else "MULTI_CLOUD"
    spof_desc = ", ".join(t.split(":")[0] for t in traps) if traps else "Disjoint failover planes"
    clamped_sli = round(max(50.0, min(100.0, float(initial_sli_pct))), 2)
    return CaseStudyProfile(
        key="custom-terraform",
        title=f"Custom Terraform Lab ({'+'.join(providers)})",
        reference_repo="infra/terraform/custom-chaos-config",
        cloud_provider=cloud_label,
        category="custom",
        summary=f"{len(nodes)} nodes · SPOFs: {spof_desc} · Initial SLI {clamped_sli}%",
        services=tuple(services),
        data_stores=tuple(stores),
        shared_fate_traps=tuple(traps),
        compliance_tags=("DORA", "SOC2", "PCI_DSS", "ISO27001"),
        primary_slo_target_pct=99.9,
        default_sector="FINANCIAL_SERVICES",
        initial_sli_pct=clamped_sli,
        connectors=tuple(connectors),
        node_defs=tuple(nodes),
        edge_defs=tuple(edges),
    )


def profile_nodes(profile: CaseStudyProfile) -> list[dict[str, str]]:
    """Return concrete node specs for syncing a profile to live UACRF services."""
    if profile.node_defs:
        return [dict(n) for n in profile.node_defs]
    nodes: list[dict[str, str]] = []
    for idx, svc in enumerate(profile.services):
        kind = "AGENT" if ("ai" in svc.lower() or "agent" in svc.lower()) else "CONVENTIONAL"
        nodes.append(
            {
                "id": svc,
                "name": svc.replace("-", " ").title(),
                "domain": profile.cloud_provider,
                "criticality": "P1" if idx < 3 else "P2",
                "kind": kind,
            }
        )
    for store in profile.data_stores:
        kind = "AGENT" if ("vertex" in store.lower() or "openai" in store.lower() or "ai" in store.lower()) else "CONVENTIONAL"
        nodes.append(
            {
                "id": store,
                "name": store.replace("-", " ").title(),
                "domain": profile.cloud_provider,
                "criticality": "P1" if ("kms" in store.lower() or "idp" in store.lower() or "rds" in store.lower() or "adb" in store.lower() or "sql" in store.lower()) else "P2",
                "kind": kind,
            }
        )
    return nodes


def profile_connectors(profile: CaseStudyProfile) -> list[dict[str, Any]]:
    """Return read-only connector definitions for syncing a profile into UACRF."""
    if profile.connectors:
        return [dict(c) for c in profile.connectors]
    provider = profile.cloud_provider if profile.cloud_provider in {"AWS", "GCP", "AZURE", "OCI"} else "AWS"
    return [
        {
            "connectionName": f"chaos-{profile.key}-{provider.lower()}",
            "provider": provider,
            "externalAccountId": f"sandbox-{profile.key}",
            "telemetrySource": f"{provider} ReadOnly Sandbox Feed",
            "regions": "us-east-1" if provider == "AWS" else "us-central1",
        }
    ]


def _node_label_and_urn(node_id: str, node_map: dict[str, dict[str, str]]) -> tuple[str, str, str]:
    info = node_map.get(node_id, {})
    display = info.get("name") or node_id
    low = node_id.lower()
    if "kms" in low or "vault" in low:
        return ("EncryptionKey", f"urn:uacrf:shared:{node_id}", display)
    if "idp" in low or "entra" in low:
        return ("IdentityProvider", f"urn:uacrf:shared:{node_id}", display)
    if "dns" in low:
        return ("DNSService", f"urn:uacrf:shared:{node_id}", display)
    if "kafka" in low or "rabbitmq" in low or "queue" in low or "bus" in low or "streaming" in low:
        return ("Queue", f"urn:uacrf:store:{node_id}", display)
    if any(k in low for k in ("rds", "sql", "dynamo", "cosmos", "adb", "redis", "postgres", "neo4j", "storage")):
        return ("Database", f"urn:uacrf:store:{node_id}", display)
    if info.get("kind") == "AGENT" or "vertex" in low or "openai" in low or "-ai" in low:
        return ("AIModel", f"urn:uacrf:service:{node_id}", display)
    return ("Service", f"urn:uacrf:service:{node_id}", display)


def build_sample_edges(profile: CaseStudyProfile) -> list[dict[str, Any]]:
    """Build UACRF /v1/graph/project-edges payloads from a profile's topology."""
    node_map = {n["id"]: n for n in profile_nodes(profile)}
    if profile.edge_defs:
        edges: list[dict[str, Any]] = []
        for src, dst, rel in profile.edge_defs:
            src_label, src_cid, src_disp = _node_label_and_urn(src, node_map)
            dst_label, dst_cid, dst_disp = _node_label_and_urn(dst, node_map)
            is_shared = dst_label in {"EncryptionKey", "IdentityProvider", "DNSService"} or "SHARED" in rel
            edges.append(
                {
                    "sourceCanonicalId": src_cid,
                    "sourceLabel": src_label,
                    "sourceDisplay": src_disp,
                    "relationshipType": rel,
                    "targetCanonicalId": dst_cid,
                    "targetLabel": dst_label,
                    "targetDisplay": dst_disp,
                    "importance": "SHARED_FATE" if is_shared else "PRIMARY",
                    "edgeState": "UNCERTAIN" if is_shared else "CONFIRMED",
                    "observationSource": "CHAOS_WORKBENCH",
                    "ownerConfirmed": not is_shared,
                }
            )
        return edges

    edges = []
    svcs = list(profile.services)
    for idx in range(len(svcs) - 1):
        src_label, src_cid, src_disp = _node_label_and_urn(svcs[idx], node_map)
        dst_label, dst_cid, dst_disp = _node_label_and_urn(svcs[idx + 1], node_map)
        rel_type = "USES_MODEL" if dst_label == "AIModel" else "CALLS"
        edges.append(
            {
                "sourceCanonicalId": src_cid,
                "sourceLabel": src_label,
                "sourceDisplay": src_disp,
                "relationshipType": rel_type,
                "targetCanonicalId": dst_cid,
                "targetLabel": dst_label,
                "targetDisplay": dst_disp,
                "importance": "PRIMARY",
                "edgeState": "CONFIRMED",
                "observationSource": "CHAOS_WORKBENCH",
                "ownerConfirmed": True,
            }
        )
    store_anchor = svcs[1] if len(svcs) > 1 else (svcs[0] if svcs else "")
    for ds_idx, ds_name in enumerate(profile.data_stores):
        src = store_anchor if ds_idx > 0 and store_anchor else (svcs[0] if svcs else ds_name)
        if src == ds_name:
            continue
        is_queue = any(k in ds_name.lower() for k in ("rabbitmq", "kafka", "pubsub", "servicebus", "streaming", "queue"))
        edges.append(
            {
                "sourceCanonicalId": f"urn:uacrf:service:{src}",
                "sourceLabel": "Service",
                "sourceDisplay": src,
                "relationshipType": "PUBLISHES_TO" if is_queue else "WRITES_TO",
                "targetCanonicalId": f"urn:uacrf:store:{ds_name}",
                "targetLabel": "Queue" if is_queue else "Database",
                "targetDisplay": ds_name,
                "importance": "PRIMARY",
                "edgeState": "CONFIRMED",
                "observationSource": "CHAOS_WORKBENCH",
                "ownerConfirmed": True,
            }
        )
    if svcs:
        entry_svc = svcs[0]
        for trap_name in profile.shared_fate_traps:
            t_upper = trap_name.upper()
            t_label = "EncryptionKey" if "KMS" in t_upper or "VAULT" in t_upper else ("IdentityProvider" if "IDP" in t_upper or "ENTRA" in t_upper or "IAM" in t_upper else "DNSService")
            t_rel = "USES_KEY" if t_label == "EncryptionKey" else ("USES_IDENTITY" if t_label == "IdentityProvider" else "USES_DNS")
            edges.append(
                {
                    "sourceCanonicalId": f"urn:uacrf:service:{entry_svc}",
                    "sourceLabel": "Service",
                    "sourceDisplay": entry_svc,
                    "relationshipType": t_rel,
                    "targetCanonicalId": f"urn:uacrf:shared:{profile.key}:{trap_name.lower().replace(' ', '-').replace('/', '-')}",
                    "targetLabel": t_label,
                    "targetDisplay": trap_name,
                    "importance": "SHARED_FATE",
                    "edgeState": "UNCERTAIN",
                    "observationSource": "CHAOS_WORKBENCH",
                    "ownerConfirmed": False,
                }
            )
    return edges


def build_path_certification_payload(
    profile: CaseStudyProfile,
    tenant_id: str,
    environment_id: str,
    target_canonical_id: str,
    *,
    force_shared_kms: bool = False,
    force_shared_dns: bool = False,
) -> dict[str, Any]:
    """Build a /v1/path-certifications payload matching the active profile's shared-fate traps."""
    trap_str = " ".join(profile.shared_fate_traps).upper()
    if profile.key == "custom-terraform":
        has_shared_kms = "KMS_KEY:" in trap_str or force_shared_kms
        has_shared_idp = "IDP:" in trap_str
        has_shared_dns = "DNS:" in trap_str or force_shared_dns
    else:
        has_shared_kms = force_shared_kms or ("KMS_KEY:" in trap_str and profile.key.startswith("tf-lab"))
        has_shared_idp = "IDP:" in trap_str and profile.key.startswith("tf-lab")
        has_shared_dns = force_shared_dns or ("DNS:" in trap_str and profile.key.startswith("tf-lab"))

    return {
        "tenantId": tenant_id,
        "environmentId": environment_id,
        "serviceCanonicalId": target_canonical_id,
        "primaryPathId": "path-primary-az1",
        "alternatePathId": "path-standby-az2",
        "primaryCorrelationDomains": {
            "KMS_KEY": "root-key-primary",
            "IDP": "oidc-primary",
            "DNS": "dns-zone-primary",
        },
        "alternateCorrelationDomains": {
            "KMS_KEY": "root-key-primary" if has_shared_kms else "root-key-secondary",
            "IDP": "oidc-primary" if has_shared_idp else "oidc-secondary",
            "DNS": "dns-zone-primary" if has_shared_dns else "dns-zone-secondary",
        },
        "graphRevision": "rev-1",
    }


def get_case_study(key: str) -> CaseStudyProfile:
    normalized = (key or "northstar").strip().lower()
    if normalized not in ALL_PROFILES:
        raise ValueError(f"Unknown case study '{key}'. Expected one of: {tuple(ALL_PROFILES.keys())}")
    return ALL_PROFILES[normalized]
