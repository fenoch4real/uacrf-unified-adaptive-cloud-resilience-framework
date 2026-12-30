package io.uacrf.discovery;

import tools.jackson.databind.json.JsonMapper;
import io.uacrf.discovery.api.DiscoveryDtos.*;
import io.uacrf.discovery.service.DiscoveryIngestionService;
import io.uacrf.discovery.service.ObservabilityAndIncidentService;
import io.uacrf.discovery.service.ObservabilityAndIncidentService.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ObservabilityAndIncidentServiceTest {

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    private DiscoveryIngestionService mockIngestion() {
        DiscoveryIngestionService ingestion = mock(DiscoveryIngestionService.class);
        when(ingestion.ingestObservation(any(TelemetryIngestRequest.class))).thenAnswer(inv -> {
            TelemetryIngestRequest r = inv.getArgument(0);
            return new ObservationDto(
                    UUID.randomUUID(), r.tenantId(), r.environmentId(), r.serviceId(),
                    r.subjectCanonicalId(), r.provider(), r.signalType(), r.metricName(),
                    r.value(), r.unit(), r.threshold(), r.severity(), r.telemetrySource(),
                    "digest", "minio://uacrf-raw/test", Instant.now(), Instant.now()
            );
        });
        return ingestion;
    }

    @Test
    void importPrometheusSliEnforcesFreshnessZeroAssumption() throws Exception {
        DiscoveryIngestionService ingestion = mockIngestion();
        ObservabilityAndIncidentService service = new ObservabilityAndIncidentService(
                ingestion, "", "http://localhost:8088", false);

        var staleResult = service.importPrometheusSli(new PrometheusSliImportRequest(
                TENANT_ID, ENV_ID, "checkout", 99.98, 0.2, 85.0,
                900, 300, null, null, false, null
        ));

        assertThat(staleResult.observationsIngested()).isEqualTo(3);
        assertThat(staleResult.evaluationOutcome()).isEqualTo("STALE_HELD_UNKNOWN");
        assertThat(staleResult.warnings()).anyMatch(w -> w.startsWith("STALE_TELEMETRY:"));
        assertThat(staleResult.observations()).allMatch(o -> "UNKNOWN".equals(o.severity()));

        var vectorJson = JsonMapper.builder().build().readTree("""
                {"status":"success","data":{"result":[{"metric":{"__name__":"http_5xx_error_rate","service":"payments"},"value":[1700000000,"2.4"]}]}}
                """);
        var vectorResult = service.importPrometheusSli(new PrometheusSliImportRequest(
                TENANT_ID, ENV_ID, "payments", null, null, null,
                15, 300, null, null, false, vectorJson
        ));

        assertThat(vectorResult.observationsIngested()).isEqualTo(1);
        assertThat(vectorResult.observations().getFirst().subjectCanonicalId()).isEqualTo("urn:uacrf:svc:payments");
        assertThat(vectorResult.observations().getFirst().severity()).isEqualTo("HIGH");
    }

    @Test
    void importDatadogAndWebhooksNormalizeWithoutAutonomousExecution() {
        DiscoveryIngestionService ingestion = mockIngestion();
        ObservabilityAndIncidentService service = new ObservabilityAndIncidentService(
                ingestion, "", "http://localhost:8088", false);

        var dd = service.importDatadogSli(new DatadogSliImportRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:ledger", 99.1, 10,
                List.of(new DatadogSeriesPoint("trace.web.request.errors", 3.5, "%", 1.0, "env:prod"))
        ));
        assertThat(dd.observationsIngested()).isEqualTo(2);

        var pd = service.ingestPagerDutyWebhook(new PagerDutyWebhookRequest(
                TENANT_ID, ENV_ID, "incident.triggered", "PD-901", null, "Checkout Gateway",
                "high", "triggered", "Elevated 502s in us-east-1"
        ));
        assertThat(pd.evaluationOutcome()).isEqualTo("INCIDENT_RECORDED_AWAITING_PROBE");
        assertThat(pd.observations().getFirst().subjectCanonicalId()).isEqualTo("urn:uacrf:svc:checkout-gateway");
        assertThat(pd.observations().getFirst().severity()).isEqualTo("CRITICAL");

        var traversal = service.ingestTraversalWebhook(new TraversalAiSreWebhookRequest(
                TENANT_ID, ENV_ID, "TRV-44", "urn:uacrf:svc:checkout",
                "urn:uacrf:cloud:aws:kms:shared-key", "Cross-region KMS throttle during failover",
                0.88, "HIGH", "SHIFT_TRAFFIC_EU_WEST_1"
        ));
        assertThat(traversal.evaluationOutcome()).isEqualTo("AI_HYPOTHESIS_LOGGED_NO_AUTONOMOUS_EXEC");
        assertThat(traversal.warnings()).anyMatch(w -> w.startsWith("ZERO_ASSUMPTION_BOUNDARY:"));

        ArgumentCaptor<TelemetryIngestRequest> captor = ArgumentCaptor.forClass(TelemetryIngestRequest.class);
        verify(ingestion, atLeast(4)).ingestObservation(captor.capture());
        assertThat(captor.getAllValues().getLast().dimensions())
                .containsEntry("governanceClassification", "AI_HYPOTHESIS_UNVERIFIED");
    }
}
