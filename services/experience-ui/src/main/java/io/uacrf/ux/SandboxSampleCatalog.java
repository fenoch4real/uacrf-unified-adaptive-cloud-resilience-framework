package io.uacrf.ux;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Built-in Nonproduction Sandbox sample application and Terraform multi-cloud lab catalog
 * so operators can preview app workloads OR complex Terraform topologies inside UX01 Sandbox
 * before deploying real cloud infrastructure into live environments.
 */
final class SandboxSampleCatalog {

    record ConnectorPreview(
            String provider,
            String connectionName,
            String regions,
            String externalAccountId
    ) {
    }

    record SampleProfile(
            String key,
            String category,
            String title,
            String provider,
            String referenceRepo,
            String summary,
            String chaosCaseStudyKey,
            List<String> services,
            List<String> dataStores,
            List<String> sharedFateTraps,
            List<ConnectorPreview> previewConnectors,
            double targetSloPct
    ) {
        Map<String, Object> toMetadataMap() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("key", key);
            out.put("category", category);
            out.put("title", title);
            out.put("provider", provider);
            out.put("referenceRepo", referenceRepo);
            out.put("summary", summary);
            out.put("chaosCaseStudyKey", chaosCaseStudyKey);
            out.put("services", services);
            out.put("dataStores", dataStores);
            out.put("sharedFateTraps", sharedFateTraps);
            out.put("previewConnectors", previewConnectors.stream().map(ConnectorPreview::provider).toList());
            out.put("targetSloPct", targetSloPct);
            return out;
        }
    }

    private static final List<SampleProfile> PROFILES = List.of(
            new SampleProfile(
                    "aws-retail",
                    "APP_SAMPLE",
                    "AWS Retail Store Sample App",
                    "AWS",
                    "aws-containers/retail-store-sample-app",
                    "5-tier e-commerce microservices with RDS Postgres, DynamoDB, RabbitMQ, MySQL, and single-region KMS/AZ traps.",
                    "aws-retail",
                    List.of("retail-ui", "checkout", "orders", "carts", "catalog"),
                    List.of("rds-postgres-orders", "dynamodb-carts", "rabbitmq-events", "mysql-catalog"),
                    List.of("KMS_KEY:arn:aws:kms:us-east-1:key/retail-master", "ZONE:us-east-1a"),
                    List.of(),
                    99.95
            ),
            new SampleProfile(
                    "gcp-boutique",
                    "APP_SAMPLE",
                    "Google Cloud Online Boutique",
                    "GCP",
                    "GoogleCloudPlatform/microservices-demo",
                    "6-service cloud-native retail storefront with Redis, Cloud SQL, and Vertex AI recommendation endpoint.",
                    "gcp-boutique",
                    List.of("frontend", "checkoutservice", "cartservice", "paymentservice", "currencyservice", "recommendationservice-ai"),
                    List.of("redis-cart", "cloud-sql-orders", "vertex-recommender"),
                    List.of("AI_VENDOR:vertex-shared-quota", "REGION:us-central1"),
                    List.of(),
                    99.9
            ),
            new SampleProfile(
                    "azure-store",
                    "APP_SAMPLE",
                    "Azure AKS Store Demo",
                    "AZURE",
                    "Azure-Samples/aks-store-demo",
                    "Event-driven AKS commerce stack with Cosmos DB, Azure Service Bus, and Azure OpenAI assistant.",
                    "azure-store",
                    List.of("store-front", "order-service", "makeline-service", "product-service"),
                    List.of("azure-cosmos-db", "azure-service-bus", "azure-openai-endpoint"),
                    List.of("IDP:entra-single-tenant", "DATA_STORE:cosmos-single-write-region"),
                    List.of(),
                    99.9
            ),
            new SampleProfile(
                    "oci-cloud",
                    "APP_SAMPLE",
                    "OCI Enterprise Cloud Native",
                    "OCI",
                    "oracle-samples/oci-cloud-native-sandbox",
                    "OKE payment and order workloads backed by Autonomous DB, OCI Streaming, and Vault KMS.",
                    "oci-cloud",
                    List.of("oke-api-gateway", "oci-orders-svc", "oci-payment-adapter", "oci-vault-kms"),
                    List.of("adb-autonomous-tx", "oci-streaming-oss", "oci-object-storage"),
                    List.of("KMS_KEY:ocid1.key.oc1.phx.master", "REGION:us-sanjose-1"),
                    List.of(),
                    99.95
            ),
            new SampleProfile(
                    "northstar",
                    "APP_SAMPLE",
                    "Northstar Checkout (UACRF Baseline)",
                    "MULTI_CLOUD",
                    "uacrf-canonical-sample-local",
                    "Canonical 3-service checkout reference showing multi-domain KMS, IdP, and DNS failover path certification.",
                    "northstar",
                    List.of("checkout-svc", "payment-api", "catalog-svc"),
                    List.of("postgres-orders", "neo4j-graph"),
                    List.of("KMS_KEY:shared-root-key", "IDP:single-oidc-issuer", "DNS:primary-zone"),
                    List.of(),
                    99.9
            ),
            new SampleProfile(
                    "tf-lab-all",
                    "TERRAFORM_LAB",
                    "Terraform 4-Cloud Complex Lab (AWS + GCP + Azure + OCI)",
                    "MULTI_CLOUD",
                    "infra/terraform/complex-multicloud-lab",
                    "Full multi-region Terraform testbed linking checkout-api, payments-core, settlement-worker, claims-gateway, ledger-archive, and ai-concierge with intentional KMS_KEY, IDP, and DNS SPOFs.",
                    "northstar",
                    List.of("checkout-api", "payments-core", "settlement-worker", "claims-gateway", "ledger-archive", "ai-concierge"),
                    List.of("dynamodb-orders", "sqs-orders-dlq", "s3-worm-ledger", "pubsub-settlement-events", "azure-servicebus-claims", "oci-worm-ledger-bucket"),
                    List.of("KMS_KEY:aws-shared-settlement-cmk", "IDP:gcp-shared-runtime-sa", "DNS:aws-route53-global-zone", "KMS_KEY:azure-shared-key-vault"),
                    List.of(
                            new ConnectorPreview("AWS", "tf-lab-aws-multiregion", "us-east-1,us-west-2", "sandbox-tf-aws-001"),
                            new ConnectorPreview("GCP", "tf-lab-gcp-multiregion", "us-central1,us-east1", "sandbox-tf-gcp-001"),
                            new ConnectorPreview("AZURE", "tf-lab-azure-multiregion", "eastus2,westus2", "sandbox-tf-azure-001"),
                            new ConnectorPreview("OCI", "tf-lab-oci-multiregion", "us-ashburn-1,us-phoenix-1", "sandbox-tf-oci-001")
                    ),
                    99.95
            ),
            new SampleProfile(
                    "tf-lab-aws",
                    "TERRAFORM_LAB",
                    "Terraform AWS Multi-Region Lab (us-east-1 + us-west-2)",
                    "AWS",
                    "infra/terraform/complex-multicloud-lab/aws.tf",
                    "Dual-region AWS Lambda, API Gateway v2, SQS+DLQ, DynamoDB, and S3 Object Lock ledger sharing a single KMS CMK & Route 53 zone SPOF.",
                    "aws-retail",
                    List.of("checkout-api", "payments-core", "settlement-worker"),
                    List.of("dynamodb-orders", "sqs-orders-dlq", "s3-worm-ledger"),
                    List.of("KMS_KEY:shared-settlement-cmk", "DNS:global-checkout-route53-zone"),
                    List.of(new ConnectorPreview("AWS", "tf-lab-aws-multiregion", "us-east-1,us-west-2", "sandbox-tf-aws-001")),
                    99.95
            ),
            new SampleProfile(
                    "tf-lab-gcp",
                    "TERRAFORM_LAB",
                    "Terraform GCP Multi-Region Lab (us-central1 + us-east1)",
                    "GCP",
                    "infra/terraform/complex-multicloud-lab/gcp.tf",
                    "Dual-region Cloud Run v2 fraud-scorer + ai-concierge, Pub/Sub event spine, and GCS archive sharing a single runtime Service Account (IDP) & private Cloud DNS zone SPOF.",
                    "gcp-boutique",
                    List.of("payments-core", "settlement-worker", "ai-concierge"),
                    List.of("pubsub-settlement-events", "gcs-artifacts-worm"),
                    List.of("IDP:gcp-shared-runtime-service-account", "DNS:global-payments-cloud-dns"),
                    List.of(new ConnectorPreview("GCP", "tf-lab-gcp-multiregion", "us-central1,us-east1", "sandbox-tf-gcp-001")),
                    99.9
            ),
            new SampleProfile(
                    "tf-lab-azure",
                    "TERRAFORM_LAB",
                    "Terraform Azure Dual-Region Lab (eastus2 + westus2)",
                    "AZURE",
                    "infra/terraform/complex-multicloud-lab/azure.tf",
                    "Dual-region Azure Function claims webhook, Service Bus intake queue, and GRS storage sharing one Key Vault (KMS_KEY) & Entra ID principal (IDP).",
                    "azure-store",
                    List.of("claims-gateway", "settlement-worker"),
                    List.of("azure-servicebus-claims", "azure-grs-storage"),
                    List.of("KMS_KEY:azure-shared-key-vault", "IDP:entra-shared-principal"),
                    List.of(new ConnectorPreview("AZURE", "tf-lab-azure-multiregion", "eastus2,westus2", "sandbox-tf-azure-001")),
                    99.9
            ),
            new SampleProfile(
                    "tf-lab-oci",
                    "TERRAFORM_LAB",
                    "Terraform OCI Streaming & WORM Vault Lab (us-ashburn-1 + us-phoenix-1)",
                    "OCI",
                    "infra/terraform/complex-multicloud-lab/oci.tf",
                    "OCI VCN ledger-archive Streaming spine and 7-day retention WORM Object Storage bucket encrypted by a shared OCI Vault master key SPOF.",
                    "oci-cloud",
                    List.of("ledger-archive", "settlement-worker"),
                    List.of("oci-streaming-ledger", "oci-worm-retention-bucket"),
                    List.of("KMS_KEY:oci-vault-shared-master-key", "REGION:us-ashburn-1"),
                    List.of(new ConnectorPreview("OCI", "tf-lab-oci-multiregion", "us-ashburn-1,us-phoenix-1", "sandbox-tf-oci-001")),
                    99.95
            )
    );

    private SandboxSampleCatalog() {
    }

    static List<Map<String, Object>> listMetadata() {
        return PROFILES.stream().map(SampleProfile::toMetadataMap).toList();
    }

    static SampleProfile find(String key) {
        if (key == null) return null;
        String norm = key.trim().toLowerCase(Locale.ROOT);
        return PROFILES.stream().filter(p -> p.key().equals(norm)).findFirst().orElse(null);
    }

    static SampleProfile buildCustomTerraformProfile(
            boolean enableAws,
            boolean enableGcp,
            boolean enableAzure,
            boolean enableOci,
            boolean includeK8sDb,
            boolean sharedKmsKey,
            boolean sharedIdp,
            boolean sharedDns) {
        List<String> services = new ArrayList<>();
        List<String> stores = new ArrayList<>();
        List<String> traps = new ArrayList<>();
        List<ConnectorPreview> connectors = new ArrayList<>();
        List<String> providers = new ArrayList<>();

        if (enableAws) {
            providers.add("AWS");
            services.add("checkout-api");
            services.add("payments-core");
            stores.add("dynamodb-orders");
            stores.add("sqs-orders-dlq");
            stores.add("s3-worm-ledger");
            connectors.add(new ConnectorPreview("AWS", "tf-custom-aws", "us-east-1,us-west-2", "sandbox-tf-aws-001"));
            if (includeK8sDb) {
                services.add("eks-checkout-cluster");
            }
        }
        if (enableGcp) {
            providers.add("GCP");
            if (!services.contains("payments-core")) services.add("payments-core");
            services.add("settlement-worker");
            services.add("ai-concierge");
            stores.add("pubsub-settlement-events");
            stores.add("gcs-artifacts-worm");
            connectors.add(new ConnectorPreview("GCP", "tf-custom-gcp", "us-central1,us-east1", "sandbox-tf-gcp-001"));
            if (includeK8sDb) {
                services.add("gke-autopilot-payments");
                stores.add("cloud-sql-orders-pg16");
            }
        }
        if (enableAzure) {
            providers.add("AZURE");
            services.add("claims-gateway");
            if (!services.contains("settlement-worker")) services.add("settlement-worker");
            stores.add("azure-servicebus-claims");
            stores.add("azure-grs-storage");
            connectors.add(new ConnectorPreview("AZURE", "tf-custom-azure", "eastus2,westus2", "sandbox-tf-azure-001"));
            if (includeK8sDb) {
                services.add("aks-claims-cluster");
            }
        }
        if (enableOci) {
            providers.add("OCI");
            services.add("ledger-archive");
            if (!services.contains("settlement-worker")) services.add("settlement-worker");
            stores.add("oci-streaming-ledger");
            stores.add("oci-worm-retention-bucket");
            connectors.add(new ConnectorPreview("OCI", "tf-custom-oci", "us-ashburn-1,us-phoenix-1", "sandbox-tf-oci-001"));
        }

        if (services.isEmpty()) {
            services.add("checkout-api");
            providers.add("AWS");
            connectors.add(new ConnectorPreview("AWS", "tf-custom-aws", "us-east-1,us-west-2", "sandbox-tf-aws-001"));
        }
        if (sharedKmsKey) traps.add("KMS_KEY:shared-settlement-cmk");
        if (sharedIdp) traps.add("IDP:shared-runtime-service-account");
        if (sharedDns) traps.add("DNS:global-shared-hosted-zone");

        String providerLabel = providers.size() > 1 ? "MULTI_CLOUD" : providers.getFirst();
        String chaosKey = providers.size() > 1 ? "northstar"
                : switch (providers.getFirst()) {
            case "AWS" -> "aws-retail";
            case "GCP" -> "gcp-boutique";
            case "AZURE" -> "azure-store";
            case "OCI" -> "oci-cloud";
            default -> "northstar";
        };
        String title = "Custom Terraform Sandbox (" + String.join(" + ", providers) + (includeK8sDb ? " · K8s/DB" : "") + ")";
        String summary = "Custom Sandbox topology (" + services.size() + " services, "
                + (traps.isEmpty() ? "isolated P5 paths" : "active SPOFs: " + String.join(", ", traps)) + ").";

        return new SampleProfile(
                "tf-custom",
                "TERRAFORM_LAB",
                title,
                providerLabel,
                "infra/terraform/complex-multicloud-lab",
                summary,
                chaosKey,
                List.copyOf(services),
                List.copyOf(stores),
                List.copyOf(traps),
                List.copyOf(connectors),
                99.95
        );
    }

    static Map<String, Object> buildPathCertificationPayload(
            java.util.UUID tenantId,
            java.util.UUID environmentId,
            java.util.UUID assessmentId,
            String serviceCanonicalId,
            boolean sharedKmsKey,
            boolean sharedIdp,
            boolean sharedDns) {
        Map<String, String> primary = new LinkedHashMap<>();
        primary.put("REGION", "primary-region");
        primary.put("ZONE", "primary-az-a");
        primary.put("KMS_KEY", sharedKmsKey ? "kms-shared-settlement-cmk" : "kms-primary-isolated");
        primary.put("IDP", sharedIdp ? "idp-shared-runtime-sa" : "idp-primary-isolated");
        primary.put("DNS", sharedDns ? "dns-shared-global-zone" : "dns-primary-isolated");

        Map<String, String> alternate = new LinkedHashMap<>();
        alternate.put("REGION", "secondary-region");
        alternate.put("ZONE", "secondary-az-b");
        alternate.put("KMS_KEY", sharedKmsKey ? "kms-shared-settlement-cmk" : "kms-secondary-isolated");
        alternate.put("IDP", sharedIdp ? "idp-shared-runtime-sa" : "idp-secondary-isolated");
        alternate.put("DNS", sharedDns ? "dns-shared-global-zone" : "dns-secondary-isolated");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenantId", tenantId);
        out.put("environmentId", environmentId);
        if (assessmentId != null) out.put("assessmentId", assessmentId);
        out.put("serviceCanonicalId", serviceCanonicalId);
        out.put("primaryPathId", "primary-multicloud-path");
        out.put("alternatePathId", "alternate-dr-path");
        out.put("primaryCorrelationDomains", primary);
        out.put("alternateCorrelationDomains", alternate);
        out.put("graphRevision", "rev-custom-1");
        return out;
    }

    static List<Map<String, Object>> buildGraphEdges(SampleProfile profile) {
        List<Map<String, Object>> edges = new ArrayList<>();
        String entry = profile.services().getFirst();
        String entryCid = "urn:uacrf:service:" + entry;

        for (int i = 1; i < profile.services().size(); i++) {
            String target = profile.services().get(i);
            String srcSvc = (profile.key().equals("tf-lab-all") && i >= 3 && profile.services().size() > 1)
                    ? profile.services().get(1)
                    : entry;
            edges.add(edgeMap("urn:uacrf:service:" + srcSvc, "Service", srcSvc, "CALLS",
                    "urn:uacrf:service:" + target, "Service", target,
                    "PRIMARY", "CONFIRMED", "SANDBOX_SAMPLE_CATALOG", true));
        }

        String anchor = profile.services().size() > 1 ? profile.services().get(1) : entry;
        String anchorCid = "urn:uacrf:service:" + anchor;
        for (int i = 0; i < Math.min(6, profile.dataStores().size()); i++) {
            String ds = profile.dataStores().get(i);
            String lower = ds.toLowerCase(Locale.ROOT);
            boolean isQueue = lower.contains("rabbitmq") || lower.contains("kafka") || lower.contains("sqs")
                    || lower.contains("pubsub") || lower.contains("servicebus") || lower.contains("service-bus")
                    || lower.contains("streaming") || lower.contains("queue");
            edges.add(edgeMap(i == 0 ? entryCid : anchorCid, "Service", i == 0 ? entry : anchor,
                    isQueue ? "PUBLISHES_TO" : "WRITES_TO",
                    "urn:uacrf:store:" + ds, isQueue ? "Queue" : "Database", ds,
                    "PRIMARY", "CONFIRMED", "SANDBOX_SAMPLE_CATALOG", true));
        }

        for (int i = 0; i < Math.min(4, profile.sharedFateTraps().size()); i++) {
            String trap = profile.sharedFateTraps().get(i);
            String upper = trap.toUpperCase(Locale.ROOT);
            String tLabel = upper.contains("KMS") || upper.contains("VAULT")
                    ? "EncryptionKey"
                    : (upper.contains("IDP") || upper.contains("ENTRA") ? "IdentityProvider" : "DNSService");
            String tRel = "EncryptionKey".equals(tLabel) ? "USES_KEY"
                    : ("IdentityProvider".equals(tLabel) ? "USES_IDENTITY" : "USES_DNS");
            String trapSlug = trap.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
            String trapSrc = (i % 2 == 1 && profile.services().size() > 1) ? anchor : entry;
            edges.add(edgeMap("urn:uacrf:service:" + trapSrc, "Service", trapSrc, tRel,
                    "urn:uacrf:shared:" + profile.key() + ":" + trapSlug, tLabel, trap,
                    "SHARED_FATE", "UNCERTAIN", "SANDBOX_SAMPLE_CATALOG", false));
        }

        return edges;
    }

    private static Map<String, Object> edgeMap(
            String srcCid, String srcLabel, String srcDisplay, String rel,
            String tgtCid, String tgtLabel, String tgtDisplay,
            String importance, String edgeState, String source, boolean confirmed) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sourceCanonicalId", srcCid);
        m.put("sourceLabel", srcLabel);
        m.put("sourceDisplay", srcDisplay);
        m.put("relationshipType", rel);
        m.put("targetCanonicalId", tgtCid);
        m.put("targetLabel", tgtLabel);
        m.put("targetDisplay", tgtDisplay);
        m.put("importance", importance);
        m.put("edgeState", edgeState);
        m.put("observationSource", source);
        m.put("ownerConfirmed", confirmed);
        return m;
    }
}
