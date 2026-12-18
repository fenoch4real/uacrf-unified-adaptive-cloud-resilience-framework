package io.uacrf.ux;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Built-in Nonproduction Sandbox sample application catalog mirroring Chaos Workbench profiles
 * so operators can switch or purge sample workloads natively inside UX01 even without Chaos Workbench.
 */
final class SandboxSampleCatalog {

    record SampleProfile(
            String key,
            String title,
            String provider,
            String referenceRepo,
            String summary,
            List<String> services,
            List<String> dataStores,
            List<String> sharedFateTraps,
            double targetSloPct
    ) {
        Map<String, Object> toMetadataMap() {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("key", key);
            out.put("title", title);
            out.put("provider", provider);
            out.put("referenceRepo", referenceRepo);
            out.put("summary", summary);
            out.put("services", services);
            out.put("dataStores", dataStores);
            out.put("sharedFateTraps", sharedFateTraps);
            out.put("targetSloPct", targetSloPct);
            return out;
        }
    }

    private static final List<SampleProfile> PROFILES = List.of(
            new SampleProfile(
                    "aws-retail",
                    "AWS Retail Store Sample App",
                    "AWS",
                    "aws-containers/retail-store-sample-app",
                    "5-tier e-commerce microservices with RDS Postgres, DynamoDB, RabbitMQ, MySQL, and single-region KMS/AZ traps.",
                    List.of("retail-ui", "checkout", "orders", "carts", "catalog"),
                    List.of("rds-postgres-orders", "dynamodb-carts", "rabbitmq-events", "mysql-catalog"),
                    List.of("KMS_KEY:arn:aws:kms:us-east-1:key/retail-master", "ZONE:us-east-1a"),
                    99.95
            ),
            new SampleProfile(
                    "gcp-boutique",
                    "Google Cloud Online Boutique",
                    "GCP",
                    "GoogleCloudPlatform/microservices-demo",
                    "6-service cloud-native retail storefront with Redis, Cloud SQL, and Vertex AI recommendation endpoint.",
                    List.of("frontend", "checkoutservice", "cartservice", "paymentservice", "currencyservice", "recommendationservice-ai"),
                    List.of("redis-cart", "cloud-sql-orders", "vertex-recommender"),
                    List.of("AI_VENDOR:vertex-shared-quota", "REGION:us-central1"),
                    99.9
            ),
            new SampleProfile(
                    "azure-store",
                    "Azure AKS Store Demo",
                    "AZURE",
                    "Azure-Samples/aks-store-demo",
                    "Event-driven AKS commerce stack with Cosmos DB, Azure Service Bus, and Azure OpenAI assistant.",
                    List.of("store-front", "order-service", "makeline-service", "product-service"),
                    List.of("azure-cosmos-db", "azure-service-bus", "azure-openai-endpoint"),
                    List.of("IDP:entra-single-tenant", "DATA_STORE:cosmos-single-write-region"),
                    99.9
            ),
            new SampleProfile(
                    "oci-cloud",
                    "OCI Enterprise Cloud Native",
                    "OCI",
                    "oracle-samples/oci-cloud-native-sandbox",
                    "OKE payment and order workloads backed by Autonomous DB, OCI Streaming, and Vault KMS.",
                    List.of("oke-api-gateway", "oci-orders-svc", "oci-payment-adapter", "oci-vault-kms"),
                    List.of("adb-autonomous-tx", "oci-streaming-oss", "oci-object-storage"),
                    List.of("KMS_KEY:ocid1.key.oc1.phx.master", "REGION:us-sanjose-1"),
                    99.95
            ),
            new SampleProfile(
                    "northstar",
                    "Northstar Checkout (UACRF Baseline)",
                    "MULTI_CLOUD",
                    "uacrf-canonical-sample-local",
                    "Canonical 3-service checkout reference showing multi-domain KMS, IdP, and DNS failover path certification.",
                    List.of("checkout-svc", "payment-api", "catalog-svc"),
                    List.of("postgres-orders", "neo4j-graph"),
                    List.of("KMS_KEY:shared-root-key", "IDP:single-oidc-issuer", "DNS:primary-zone"),
                    99.9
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

    static List<Map<String, Object>> buildGraphEdges(SampleProfile profile) {
        List<Map<String, Object>> edges = new ArrayList<>();
        String entry = profile.services().getFirst();
        String entryCid = "urn:uacrf:service:" + entry;

        for (int i = 1; i < profile.services().size(); i++) {
            String target = profile.services().get(i);
            edges.add(edgeMap(entryCid, "Service", entry, "CALLS",
                    "urn:uacrf:service:" + target, "Service", target,
                    "PRIMARY", "CONFIRMED", "SANDBOX_SAMPLE_CATALOG", true));
        }

        String anchor = profile.services().size() > 1 ? profile.services().get(1) : entry;
        String anchorCid = "urn:uacrf:service:" + anchor;
        for (int i = 0; i < Math.min(3, profile.dataStores().size()); i++) {
            String ds = profile.dataStores().get(i);
            String lower = ds.toLowerCase(Locale.ROOT);
            boolean isQueue = lower.contains("rabbitmq") || lower.contains("kafka")
                    || lower.contains("service-bus") || lower.contains("streaming") || lower.contains("queue");
            edges.add(edgeMap(i == 0 ? entryCid : anchorCid, "Service", i == 0 ? entry : anchor,
                    isQueue ? "PUBLISHES_TO" : "WRITES_TO",
                    "urn:uacrf:store:" + ds, isQueue ? "Queue" : "Database", ds,
                    "PRIMARY", "CONFIRMED", "SANDBOX_SAMPLE_CATALOG", true));
        }

        for (int i = 0; i < Math.min(2, profile.sharedFateTraps().size()); i++) {
            String trap = profile.sharedFateTraps().get(i);
            String upper = trap.toUpperCase(Locale.ROOT);
            String tLabel = upper.contains("KMS") || upper.contains("VAULT")
                    ? "EncryptionKey"
                    : (upper.contains("IDP") || upper.contains("ENTRA") ? "IdentityProvider" : "DNSService");
            String tRel = "EncryptionKey".equals(tLabel) ? "USES_KEY"
                    : ("IdentityProvider".equals(tLabel) ? "USES_IDENTITY" : "USES_DNS");
            String trapSlug = trap.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
            edges.add(edgeMap(entryCid, "Service", entry, tRel,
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
