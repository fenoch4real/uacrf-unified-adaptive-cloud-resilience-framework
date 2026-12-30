package io.uacrf.discovery;

import tools.jackson.databind.json.JsonMapper;
import io.uacrf.discovery.api.DiscoveryDtos.CreateConnectionRequest;
import io.uacrf.discovery.api.DiscoveryDtos.SampleScenarioRequest;
import io.uacrf.discovery.api.DiscoveryDtos.TelemetryIngestRequest;
import io.uacrf.discovery.api.DiscoveryDtos.UpdateTelemetryStreamPolicyRequest;
import io.uacrf.discovery.service.ContinuousTelemetryStreamService;
import io.uacrf.discovery.service.DiscoveryIngestionService;
import io.uacrf.discovery.service.PiiPhiScrubber;
import io.uacrf.outbox.TenantContext;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Testcontainers
class DiscoveryServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    @Autowired
    private DiscoveryIngestionService service;

    @Autowired
    private ContinuousTelemetryStreamService streamService;

    @Autowired
    private PiiPhiScrubber scrubber;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private TransactionTemplate txTemplate;

    @Test
    void listsSeededConnectionsAndLoadsSampleLocalMultiCloudAndAiTelemetry() {
        var connections = service.listConnections(TENANT_ID, ENV_ID);
        assertEquals(6, connections.size());
        assertTrue(connections.stream().anyMatch(c -> "AZURE".equals(c.provider()) && "ATTENTION_NEEDED".equals(c.status())));
        assertTrue(connections.stream().anyMatch(c -> "OCI".equals(c.provider()) && "CONNECTED".equals(c.status())));

        var result = service.loadSampleLocalScenario(new SampleScenarioRequest(TENANT_ID, ENV_ID, "checkout-v43"));
        assertEquals("SAMPLE_LOCAL", result.telemetrySource());
        assertEquals("SAMPLE_ONLY", result.provenanceClass());
        assertEquals(6, result.observationsCreated());
        assertEquals(12, result.edgesDiscovered());

        var edges = service.listDiscoveredEdges(TENANT_ID, ENV_ID);
        assertEquals(12, edges.size());
        assertTrue(edges.stream().anyMatch(e -> "UNCERTAIN".equals(e.edgeState()) && "Payments gateway".equals(e.targetDisplay())));
        assertTrue(edges.stream().anyMatch(e -> "USES_FEATURES_FROM".equals(e.relationshipType())));
    }

    @Test
    void registersAllMultiCloudAdaptersAndScrubsPiiSecretsBeforeStorage() {
        var adapters = service.listRegisteredAdapters();
        var keys = adapters.stream().map(m -> m.get("providerKey")).collect(java.util.stream.Collectors.toSet());
        assertTrue(keys.containsAll(java.util.Set.of("AWS", "GCP", "AZURE", "OCI", "OTEL", "MULTI_CLOUD_SAMPLE")));

        var scrubbed = scrubber.scrubText("user=alice@example.com ssn=123-45-6789 token=Bearer secret123");
        assertEquals(3, scrubbed.redactionsApplied());
        assertFalse(scrubbed.sanitizedText().contains("alice@example.com"));
        assertFalse(scrubbed.sanitizedText().contains("123-45-6789"));
        assertFalse(scrubbed.sanitizedText().contains("secret123"));

        var obs = service.ingestObservation(new TelemetryIngestRequest(
                TENANT_ID, ENV_ID, null, "urn:uacrf:svc:checkout:alice@example.com",
                "OCI", "LOG", "auth_failure", 1.0, "count", 0.0, "HIGH",
                "OCI_MONITORING_LIVE", Map.of("patientSsn", "123-45-6789")
        ));
        assertFalse(obs.subjectCanonicalId().contains("alice@example.com"));
        assertTrue(obs.subjectCanonicalId().contains("[REDACTED_PII_EMAIL]"));
    }

    @Test
    void normalizesAndPersistsMultiCloudInventoryToPostgresAndFailsClosedOnDisabledLivePoll() {
        var profiles = service.listInventoryProfiles();
        assertEquals(4, profiles.size());
        assertEquals(20, service.listResourceFamilies().size());

        var normalized = service.normalizeInventory(new io.uacrf.discovery.api.DiscoveryDtos.InventoryNormalizeRequest(
                TENANT_ID, ENV_ID, "GCP", "CLOUD_ASSET_FIXTURE", true,
                java.util.List.of(new io.uacrf.discovery.api.DiscoveryDtos.RawCloudAssetRecord(
                        "//sqladmin.googleapis.com/projects/uacrf-demo/instances/orders-pg",
                        "sqladmin.googleapis.com/Instance",
                        "orders-pg",
                        "urn:uacrf:svc:order-service",
                        "us-central1",
                        "us-central1-a",
                        "fd-gcp-us-central1",
                        null, null, null, null, Map.of()
                ))
        ));
        assertEquals(1, normalized.assetsNormalized());
        assertEquals("Database", normalized.edges().getFirst().targetLabel());
        assertTrue(service.listDiscoveredEdges(TENANT_ID, ENV_ID).stream()
                .anyMatch(e -> "orders-pg".equals(e.targetDisplay()) && "READS_FROM".equals(e.relationshipType())));

        var pollEx = assertThrows(io.uacrf.discovery.api.DiscoveryDomainException.class,
                () -> service.pollCloudInventory(new io.uacrf.discovery.api.DiscoveryDtos.InventoryPollRequest(
                        TENANT_ID, ENV_ID, "AZURE", "*")));
        assertEquals("PROVIDER_ADAPTER_DISABLED", pollEx.getCode());
    }

    @Test
    void togglesContinuousStreamVsOnDemandAndIngestsOtelTelemetryWithGraphCorrelation() throws Exception {
        // Seeded default tenant starts in ON_DEMAND_ONLY mode.
        var seededPolicy = streamService.getPolicy(TENANT_ID, ENV_ID);
        assertEquals("ON_DEMAND_ONLY", seededPolicy.streamMode());
        assertFalse(seededPolicy.continuousEnabled());

        // Use an isolated tenant/environment UUID so seeded discovered_edge assertions stay isolated.
        UUID streamTenant = UUID.fromString("aaaaaaaa-aaaa-7aaa-8aaa-aaaaaaaaaaaa");
        UUID streamEnv = UUID.fromString("bbbbbbbb-bbbb-7bbb-8bbb-bbbbbbbbbbbb");
        var initialPolicy = streamService.getPolicy(streamTenant, streamEnv);
        assertEquals("ON_DEMAND_ONLY", initialPolicy.streamMode());
        assertFalse(initialPolicy.continuousEnabled());

        var skippedTick = streamService.triggerCycle(streamTenant, streamEnv, false);
        assertFalse(skippedTick.executed());

        var otlpJson = JsonMapper.builder().build().readTree("""
                {
                  "resourceSpans": [{
                    "resource": {
                      "attributes": [
                        {"key": "service.name", "value": {"stringValue": "orders-api"}},
                        {"key": "cloud.provider", "value": {"stringValue": "oci"}},
                        {"key": "k8s.cluster.name", "value": {"stringValue": "prod-oke-1"}}
                      ]
                    },
                    "scopeSpans": [{
                      "spans": [{
                        "name": "POST /orders",
                        "attributes": [
                          {"key": "peer.service", "value": {"stringValue": "inventory-api"}},
                          {"key": "db.system", "value": {"stringValue": "postgresql"}},
                          {"key": "db.name", "value": {"stringValue": "orders-adb"}},
                          {"key": "oci.bucket", "value": {"stringValue": "orders-receipts"}}
                        ],
                        "status": {"code": 2}
                      }]
                    }]
                  }],
                  "resourceMetrics": [{
                    "resource": {"attributes": [{"key": "service.name", "value": {"stringValue": "orders-api"}}]},
                    "scopeMetrics": [{
                      "metrics": [{"name": "http.server.duration", "unit": "ms", "gauge": {"dataPoints": [{"asDouble": 142.5}]}}]
                    }]
                  }],
                  "resourceLogs": [{
                    "resource": {"attributes": [{"key": "service.name", "value": {"stringValue": "orders-api"}}]},
                    "scopeLogs": [{
                      "logRecords": [{"severityText": "ERROR", "body": {"stringValue": "Retry budget exceeded for user@example.com"}}]
                    }]
                  }]
                }
                """);

        // Blocked cleanly in ON_DEMAND_ONLY mode unless forced or switched to CONTINUOUS_STREAM.
        var pausedOtel = streamService.ingestOtelJson(streamTenant, streamEnv, false, otlpJson);
        assertFalse(pausedOtel.accepted());
        assertEquals("ON_DEMAND_ONLY", pausedOtel.streamMode());

        // Toggle to CONTINUOUS_STREAM
        var continuous = streamService.updatePolicy(new UpdateTelemetryStreamPolicyRequest(
                streamTenant, streamEnv, true, null, 30, "GCP,AWS,AZURE,OCI", "Enable live stream test", "TestRunner"));
        assertEquals("CONTINUOUS_STREAM", continuous.streamMode());
        assertTrue(continuous.continuousEnabled());
        assertTrue(continuous.otelIngestEnabled());

        var executedTick = streamService.triggerCycle(streamTenant, streamEnv, false);
        assertTrue(executedTick.executed());

        var otelResult = streamService.ingestOtelJson(streamTenant, streamEnv, false, otlpJson);
        assertTrue(otelResult.accepted());
        assertEquals(3, otelResult.observationsIngested());
        assertEquals(4, otelResult.edgesDiscovered());

        var edges = service.listDiscoveredEdges(streamTenant, streamEnv);
        assertTrue(edges.stream().anyMatch(e -> "urn:uacrf:svc:orders-api".equals(e.sourceCanonicalId())
                && "CALLS".equals(e.relationshipType()) && "urn:uacrf:svc:inventory-api".equals(e.targetCanonicalId())));
        assertTrue(edges.stream().anyMatch(e -> "DEPLOYED_IN".equals(e.relationshipType()) && "Cluster".equals(e.targetLabel())));
        assertTrue(edges.stream().anyMatch(e -> "READS_FROM".equals(e.relationshipType()) && "Database".equals(e.targetLabel())));
        assertTrue(edges.stream().anyMatch(e -> "READS_FROM".equals(e.relationshipType()) && "DataStore".equals(e.targetLabel())));
        assertTrue(service.listObservations(streamTenant, streamEnv).stream()
                .noneMatch(o -> o.rawReference().contains("user@example.com")));

        // Toggle cleanly back to ON_DEMAND_ONLY
        var restored = streamService.updatePolicy(new UpdateTelemetryStreamPolicyRequest(
                streamTenant, streamEnv, false, null, 60, "GCP,AWS,AZURE,OCI", "Return to on-demand", "TestRunner"));
        assertEquals("ON_DEMAND_ONLY", restored.streamMode());
        assertFalse(streamService.triggerCycle(streamTenant, streamEnv, false).executed());
    }

    @Test
    void persistsMultiAccountMultiRegionConnectionsAndIsolatesByTenant() {
        UUID customerTenant = UUID.fromString("aaaaaaaa-1111-7111-8111-111111111111");
        UUID customerEnv = UUID.fromString("bbbbbbbb-2222-7222-8222-222222222222");

        var awsProd = service.createConnection(new CreateConnectionRequest(
                customerTenant, customerEnv,
                "AWS Payments Prod", "AWS", "READ_ONLY", "LIVE_ADAPTER",
                null, "Multi-region payments clusters",
                "111122223333", null, "arn:aws:iam::111122223333:role/uacrf-ro", "uacrf-ext-01",
                "us-east-1,us-west-2", true
        ));
        var awsSandbox = service.createConnection(new CreateConnectionRequest(
                customerTenant, customerEnv,
                "AWS Sandbox EU", "AWS", "READ_ONLY", "LIVE_ADAPTER",
                null, "On-demand only sandbox",
                "444455556666", null, "arn:aws:iam::444455556666:role/uacrf-ro", "uacrf-ext-02",
                "eu-central-1", false
        ));
        var gcpProj = service.createConnection(new CreateConnectionRequest(
                customerTenant, customerEnv,
                "GCP Core Platform", "GCP", "READ_ONLY", "LIVE_ADAPTER",
                null, "GCP asset search",
                "core-platform-prod", "projects/core-platform-prod", null, null,
                "us-central1,us-east1", true
        ));
        var ociTenancy = service.createConnection(new CreateConnectionRequest(
                customerTenant, customerEnv,
                "OCI Phoenix/Ashburn", "OCI", "READ_ONLY", "LIVE_ADAPTER",
                null, "Multi-region OCI",
                "ocid1.tenancy.oc1..prod", "ocid1.compartment.oc1..payments", "PROD_OCI", null,
                "us-ashburn-1,us-phoenix-1", true
        ));

        var list = service.listConnections(customerTenant, customerEnv);
        assertEquals(4, list.size());
        assertEquals("111122223333", awsProd.externalAccountId());
        assertEquals("us-east-1,us-west-2", awsProd.regions());
        assertTrue(awsProd.continuousEnabled());
        assertFalse(awsSandbox.continuousEnabled());
        assertEquals("core-platform-prod", gcpProj.externalAccountId());
        assertEquals("PROD_OCI", ociTenancy.roleArnOrProfile());

        // Seeded demo tenant remains completely isolated
        assertEquals(6, service.listConnections(TENANT_ID, ENV_ID).size());

        // Pillar 1: 1-Click Cloud Onboarding IaC Packs + Connection Read-Only Verification
        var awsPack = service.generateOnboardingPack("AWS", customerTenant, "111122223333", "us-east-1");
        assertTrue(awsPack.snippet().contains("UACRFReadOnlyRole"));
        assertTrue(awsPack.externalId().startsWith("uacrf-"));
        var gcpPack = service.generateOnboardingPack("GCP", customerTenant, "core-platform-prod", "us-central1");
        assertTrue(gcpPack.snippet().contains("google_service_account"));

        var verifyOk = service.verifyConnection(customerTenant, customerEnv, awsProd.connectionId());
        assertTrue(verifyOk.verified());
        assertEquals("VERIFIED_READ_ONLY", verifyOk.status());

        // Part A: Live/normalized discovery surfaces unregistered service candidates while excluding SAMPLE_LOCAL
        service.loadSampleLocalScenario(new SampleScenarioRequest(customerTenant, customerEnv, "checkout-v43"));
        service.normalizeInventory(new io.uacrf.discovery.api.DiscoveryDtos.InventoryNormalizeRequest(
                customerTenant, customerEnv, "AWS", "LIVE_ADAPTER", true,
                java.util.List.of(new io.uacrf.discovery.api.DiscoveryDtos.RawCloudAssetRecord(
                        "arn:aws:eks:us-east-1:111122223333:cluster/inventory-api",
                        "aws::eks::cluster",
                        "inventory-api",
                        null,
                        "us-east-1",
                        "us-east-1a",
                        "fd-aws-us-east-1",
                        null, null, null, null, Map.of("service", "inventory-api")
                ))
        ));
        var candidates = service.listServiceCandidates(customerTenant, customerEnv, false);
        assertEquals(1, candidates.size());
        assertEquals("urn:uacrf:svc:inventory-api", candidates.getFirst().canonicalId());
        assertEquals("inventory-api", candidates.getFirst().suggestedName());
        assertTrue(candidates.getFirst().providers().contains("AWS"));
        assertEquals("CONFIRMED", candidates.getFirst().bindingStatus());
        assertTrue(candidates.getFirst().confidence() >= 0.90);
    }

    @Test
    void enforcesPostgresRowLevelSecurityViaTenantContextAndRlsDataSource() {
        try {
            TenantContext.setTenantId(UUID.fromString("99999999-9999-7999-8999-999999999999"));
            txTemplate.executeWithoutResult(status -> {
                jdbcTemplate.execute("DO $$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'uacrf_rls_app') THEN CREATE ROLE uacrf_rls_app NOINHERIT; END IF; END $$;");
                jdbcTemplate.execute("GRANT USAGE ON SCHEMA discovery TO uacrf_rls_app;");
                jdbcTemplate.execute("GRANT SELECT ON discovery.connector_connection TO uacrf_rls_app;");
                jdbcTemplate.execute("SET LOCAL ROLE uacrf_rls_app;");

                Integer visibleToOther = jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM discovery.connector_connection", Integer.class);
                assertEquals(0, visibleToOther);
            });

            TenantContext.setTenantId(TENANT_ID);
            txTemplate.executeWithoutResult(status -> {
                jdbcTemplate.execute("SET LOCAL ROLE uacrf_rls_app;");
                Integer visibleToSeeded = jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM discovery.connector_connection", Integer.class);
                assertTrue(visibleToSeeded != null && visibleToSeeded >= 6);
            });
        } finally {
            TenantContext.clear();
        }
    }
}
