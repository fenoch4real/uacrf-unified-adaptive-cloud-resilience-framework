package io.uacrf.core.objectives;

import io.uacrf.core.objectives.api.ObjectivesDtos.EvaluateRiskRequest;
import io.uacrf.core.objectives.api.ObjectivesDtos.EvaluateTelemetrySignalRequest;
import io.uacrf.core.objectives.service.ObjectiveImportService;
import io.uacrf.core.objectives.service.ObjectivesControlService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = io.uacrf.core.ControlCoreApplication.class)
@Testcontainers
class ObjectivesServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    @Autowired
    private ObjectivesControlService service;

    @Autowired
    private ObjectiveImportService importService;

    @Test
    void evaluatesMultiLayerRulesIntoRiskStatesAndFailClosedUnknownOnStaleTelemetry() {
        var baseline = service.listRiskEvaluations(TENANT_ID, ENV_ID);
        assertFalse(baseline.isEmpty());
        assertEquals("ELEVATED", baseline.getFirst().riskState());

        // Security anomaly + severe drop -> CRITICAL
        var critical = service.evaluateRisk(new EvaluateRiskRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "Checkout service", "Place Order", "Maya Chen",
                70.2, 88.0, true, false, false
        ));
        assertEquals("CRITICAL", critical.riskState());
        assertTrue(critical.triggeredRules().stream().anyMatch(r -> "SEC-AUTH-001".equals(r.ruleId())));

        // Stale telemetry -> UNKNOWN (never defaults to NORMAL)
        var unknown = service.evaluateRisk(new EvaluateRiskRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "Checkout service", "Place Order", "Maya Chen",
                99.9, 10.0, false, false, true
        ));
        assertEquals("UNKNOWN", unknown.riskState());

        // Section 8 full layer rules (INF-CMP-001, INF-STR-001, INF-NET-001, PLT-QUE-001, DAT-DB-001)
        var layerEval = service.evaluateRisk(new EvaluateRiskRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "Checkout service", "Place Order", "Maya Chen",
                99.8, 40.0, false, false, false,
                8.0, 88.0, 2.5, 120, 94.0
        ));
        assertEquals("CRITICAL", layerEval.riskState());
        var ids = layerEval.triggeredRules().stream().map(r -> r.ruleId()).toList();
        assertTrue(ids.containsAll(java.util.List.of("INF-CMP-001", "INF-STR-001", "INF-NET-001", "PLT-QUE-001", "DAT-DB-001")));

        // S05 import preview & conflict resolution
        var conflict = importService.previewImport(new ObjectiveImportService.ImportPreviewRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "http.availability",
                new BigDecimal("99.95"), new BigDecimal("99.50")));
        assertEquals("CONFLICT_DETECTED", conflict.resolutionStrategy());
        var resolved = importService.resolveConflict(conflict.conflictId(),
                new ObjectiveImportService.ResolveConflictRequest(TENANT_ID, ENV_ID, "KEEP_STRICT_LOCAL", "Maya Chen"));
        assertEquals("KEEP_STRICT_LOCAL", resolved.resolutionStrategy());
    }

    @Test
    void evaluatesTelemetrySignalsRespectingP4QualificationAndNoSyntheticFallback() {
        UUID tId = UUID.fromString("dddd1111-1111-7111-8111-111111111111");
        UUID eId = UUID.fromString("eeee2222-2222-7222-8222-222222222222");

        var elevated = service.evaluateFromTelemetry(new EvaluateTelemetrySignalRequest(
                tId, eId, "urn:uacrf:svc:payments-stream", null, null, "OTEL_STREAM",
                true, 18.4, null, 89.0, false, false, false,
                null, null, null, null, null
        ));
        assertEquals("ELEVATED", elevated.riskState());
        assertEquals(81.6, elevated.observedSliValue(), 0.01);
        assertTrue(elevated.triggeredRules().stream().anyMatch(r -> "APP-ERR-001".equals(r.ruleId())));
        assertTrue(elevated.triggeredRules().stream().anyMatch(r -> "INF-SAT-001".equals(r.ruleId())));

        // P4 gate: SAMPLE_LOCAL or unqualified signal must fail closed to UNKNOWN even when successRatePct is 99.9
        var sampleBlocked = service.evaluateFromTelemetry(new EvaluateTelemetrySignalRequest(
                tId, eId, "urn:uacrf:svc:payments-stream", null, null, "SAMPLE_LOCAL",
                true, null, 99.9, 10.0, false, false, false,
                null, null, null, null, null
        ));
        assertEquals("UNKNOWN", sampleBlocked.riskState());
        assertTrue(sampleBlocked.triggeredRules().stream().anyMatch(r -> "GOV-TEL-001".equals(r.ruleId())));

        // Production environment zero-assumption hold: ungrounded caller metrics without fresh S04 evidence -> UNKNOWN
        UUID prodEnvId = UUID.fromString("22222222-2222-7222-8222-222222222223");
        var ungroundedProd = service.evaluateRisk(new EvaluateRiskRequest(
                TENANT_ID, prodEnvId, "urn:uacrf:svc:prod-unverified-" + UUID.randomUUID().toString().substring(0, 6),
                "Prod Checkout", "Place Order", "Maya Chen",
                99.95, 15.0, false, false, false
        ));
        assertEquals("UNKNOWN", ungroundedProd.riskState());
        assertTrue(ungroundedProd.explanationSummary().contains("Production zero-assumption hold"));
    }
}
