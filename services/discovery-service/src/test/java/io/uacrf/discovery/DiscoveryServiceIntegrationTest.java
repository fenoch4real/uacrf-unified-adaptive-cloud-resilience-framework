package io.uacrf.discovery;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.discovery.api.DiscoveryDtos.SampleScenarioRequest;
import io.uacrf.discovery.api.DiscoveryDtos.TelemetryIngestRequest;
import io.uacrf.discovery.api.DiscoveryDtos.UpdateTelemetryStreamPolicyRequest;
import io.uacrf.discovery.service.ContinuousTelemetryStreamService;
import io.uacrf.discovery.service.DiscoveryIngestionService;
import io.uacrf.discovery.service.PiiPhiScrubber;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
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

        var otlpJson = new ObjectMapper().readTree("""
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
}
