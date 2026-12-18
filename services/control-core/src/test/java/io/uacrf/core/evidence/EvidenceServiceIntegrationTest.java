package io.uacrf.core.evidence;

import io.uacrf.core.evidence.api.EvidenceDomainException;
import io.uacrf.core.evidence.api.EvidenceDtos.QualifyTelemetryBatchRequest;
import io.uacrf.core.evidence.api.EvidenceDtos.SubmitEvidenceRequest;
import io.uacrf.core.evidence.api.EvidenceDtos.TelemetrySignalInput;
import io.uacrf.core.evidence.service.EvidenceQualificationService;
import io.uacrf.core.evidence.service.EvidenceRepository;
import io.uacrf.core.evidence.service.ObjectLockWormClient;
import io.uacrf.core.evidence.service.QualificationEngine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = io.uacrf.core.ControlCoreApplication.class)
@Testcontainers
class EvidenceServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    static GenericContainer<?> s3 = new GenericContainer<>("localstack/localstack:3.8")
            .withExposedPorts(4566)
            .withEnv("SERVICES", "s3")
            .waitingFor(Wait.forHttp("/_localstack/health").forPort(4566));

    @DynamicPropertySource
    static void registerS3Props(DynamicPropertyRegistry registry) {
        registry.add("uacrf.evidence.s3.enabled", () -> "true");
        registry.add("uacrf.evidence.s3.object-lock-enabled", () -> "true");
        registry.add("uacrf.evidence.minio-endpoint", () -> "http://" + s3.getHost() + ":" + s3.getMappedPort(4566));
    }

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");
    private static final UUID PKG_ID = UUID.fromString("66666666-6666-7666-8666-666666666601");

    @Autowired
    private EvidenceQualificationService service;

    @Autowired
    private EvidenceRepository repository;

    @Autowired
    private QualificationEngine qualificationEngine;

    @Autowired
    private ObjectLockWormClient wormClient;

    @Test
    void enforcesNoSyntheticFallbackAndCompletesPackageWhenRealEvidenceSubmitted() {
        var initial = service.getPackage(TENANT_ID, ENV_ID, PKG_ID);
        assertEquals("MISSING_REQUIRED", initial.completenessStatus());
        assertEquals("UNKNOWN", initial.recoveryReadiness());

        // Reject attempting to satisfy e2e transaction probe with an approved runbook or agent summary
        EvidenceDomainException ex = assertThrows(EvidenceDomainException.class, () ->
                service.submitEvidence(PKG_ID, new SubmitEvidenceRequest(
                        TENANT_ID, ENV_ID, "e2e_transaction_probe", "KNOWLEDGE_DOC",
                        "Runbook says probe usually passes", "rev-sample-local-0001", 3600, Map.of()
                )));
        assertEquals("SYNTHETIC_FALLBACK_FORBIDDEN", ex.getCode());

        // Export draft includes missing disclosures
        var draftExport = service.exportPackage(TENANT_ID, ENV_ID, PKG_ID);
        assertEquals("DRAFT_WITH_DISCLOSURES", draftExport.exportKind());
        assertFalse(draftExport.limitations().isEmpty());

        // Submit valid transaction probe + rollback compatibility -> package becomes COMPLETE / QUALIFIED
        service.submitEvidence(PKG_ID, new SubmitEvidenceRequest(
                TENANT_ID, ENV_ID, "e2e_transaction_probe", "TRANSACTION_PROBE",
                "Synthetic Place Order probe succeeded 20/20", "rev-sample-local-0001", 3600,
                Map.of("probeSuccessRate", 1.0, "samples", 20)
        ));
        var completed = service.submitEvidence(PKG_ID, new SubmitEvidenceRequest(
                TENANT_ID, ENV_ID, "rollback_compatibility", "COMPATIBILITY_CHECK",
                "v42 schema & API backwards-compatibility verified by service owner", "rev-sample-local-0001", 3600,
                Map.of("targetVersion", "v42", "capacityRatio", 1.35)
        ));

        assertEquals("COMPLETE", completed.completenessStatus());
        assertEquals("QUALIFIED", completed.recoveryReadiness());

        var aiEvidence = service.listAiEvidence(TENANT_ID, ENV_ID, "urn:uacrf:svc:payment");
        assertEquals(6, aiEvidence.size());
    }

    @Test
    void qualifiesStreamedTelemetryBatchFiltersSyntheticAndForwardsToObjectives() {
        UUID tId = UUID.fromString("dddd1111-1111-7111-8111-111111111111");
        UUID eId = UUID.fromString("eeee2222-2222-7222-8222-222222222222");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockObjServer = MockRestServiceServer.bindTo(builder).build();
        mockObjServer.expect(org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo("/v1/control/evaluate-telemetry"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.content()
                        .string(org.hamcrest.Matchers.allOf(
                                org.hamcrest.Matchers.containsString("\"serviceCanonicalId\":\"urn:uacrf:svc:payments-stream\""),
                                org.hamcrest.Matchers.containsString("\"evidenceQualified\":true"),
                                org.hamcrest.Matchers.containsString("\"errorRatePct\":18.4"),
                                org.hamcrest.Matchers.containsString("\"cpuSaturationPct\":91.5")
                        )))
                .andRespond(org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess("{}", MediaType.APPLICATION_JSON));

        EvidenceQualificationService forwardingService = new EvidenceQualificationService(
                repository, qualificationEngine, wormClient, "http://objectives-mock", true
        );
        forwardingService.setObjectivesRestClientForTesting(builder.build());

        var result = forwardingService.ingestTelemetryBatch(new QualifyTelemetryBatchRequest(
                tId, eId,
                List.of(
                        new TelemetrySignalInput(UUID.randomUUID(), "urn:uacrf:svc:payments-stream", "OTEL",
                                "OTEL_METRIC", "http.server.error_rate_pct", 18.4, "%", 5.0,
                                "CRITICAL", "OTEL_STREAM", "sha256:sig1", Instant.now()),
                        new TelemetrySignalInput(UUID.randomUUID(), "urn:uacrf:svc:payments-stream", "OTEL",
                                "OTEL_METRIC", "process.cpu.saturation_pct", 91.5, "%", 85.0,
                                "ELEVATED", "OTEL_STREAM", "sha256:sig2", Instant.now()),
                        new TelemetrySignalInput(UUID.randomUUID(), "urn:uacrf:svc:payments-stream", "SAMPLE",
                                "SYNTHETIC", "sample.metric", 99.0, "%", null,
                                "INFO", "SAMPLE_LOCAL", "sha256:sample", Instant.now()),
                        new TelemetrySignalInput(UUID.randomUUID(), "urn:uacrf:svc:payments-stream", "MOCK",
                                "SYNTHETIC", "synthetic.fallback", 100.0, "%", null,
                                "INFO", "SYNTHETIC_FALLBACK", "sha256:synth", Instant.now()),
                        new TelemetrySignalInput(UUID.randomUUID(), "urn:uacrf:svc:payments-stream", "UNVERIFIED",
                                "METRIC", "missing.source", 100.0, "%", null,
                                "INFO", null, "sha256:null", Instant.now())
                )
        ));

        assertEquals(5, result.receivedCount());
        assertEquals(2, result.qualifiedCount());
        assertEquals(3, result.disqualifiedOrSkippedCount());
        assertEquals(1, result.packagesUpdated());
        assertEquals(1, result.riskEvaluationsTriggered());

        var packages = forwardingService.listPackages(tId, eId);
        assertEquals(1, packages.size());
        var pkg = packages.getFirst();
        // Live telemetry qualified, while missing synthetic transaction probe remains strictly UNKNOWN
        assertEquals("MISSING_REQUIRED", pkg.completenessStatus());
        assertEquals("UNKNOWN", pkg.recoveryReadiness());
        assertTrue(pkg.items().stream().anyMatch(i -> "error_rate_telemetry".equals(i.itemKey()) && "QUALIFIED".equals(i.qualificationState())));
        assertTrue(pkg.items().stream().anyMatch(i -> "e2e_transaction_probe".equals(i.itemKey()) && "UNKNOWN".equals(i.qualificationState())));

        mockObjServer.verify();
    }
}
