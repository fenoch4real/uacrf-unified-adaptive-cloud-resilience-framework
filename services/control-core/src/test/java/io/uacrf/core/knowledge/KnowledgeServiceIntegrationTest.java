package io.uacrf.core.knowledge;

import io.uacrf.core.knowledge.api.KnowledgeDomainException;
import io.uacrf.core.knowledge.api.KnowledgeDtos.*;
import io.uacrf.core.knowledge.service.KnowledgeGovernanceService;
import io.uacrf.core.knowledge.service.QuantitativeShadowEngine;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = io.uacrf.core.ControlCoreApplication.class)
@Testcontainers
class KnowledgeServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");
    private static final UUID AUTHOR_ID = UUID.fromString("33333333-3333-7333-8333-333333333301");
    private static final UUID REVIEWER_ID = UUID.fromString("33333333-3333-7333-8333-333333333303");
    private static final UUID LEARNING_ID = UUID.fromString("eeee2222-2222-7222-8222-222222222201");

    @Autowired
    private KnowledgeGovernanceService service;

    @Autowired
    private QuantitativeShadowEngine quantitative;

    @Autowired
    private io.uacrf.core.knowledge.service.MlPromotionService mlPromotionService;

    @Autowired
    private io.uacrf.core.knowledge.service.MlTrainingOrchestrationService mlTrainingService;

    @Autowired
    private io.uacrf.core.knowledge.service.AdaptationLifecycleService adaptationService;

    @Test
    void enforcesKnowledgeQuarantineLearningClosureExperimentAbortAndQuantitativeBenchmarks() {
        // S08 Knowledge quarantine + separation of duties
        var art = service.submitArticle(AUTHOR_ID, new CreateArticleRequest(
                TENANT_ID, ENV_ID, "OPS-3001", "RUNBOOK", "Payment gateway failover check",
                "Validate idempotent retry keys.", "Luis Romero"
        ));
        assertEquals("QUARANTINED", art.status());

        KnowledgeDomainException selfEx = assertThrows(KnowledgeDomainException.class, () ->
                service.reviewArticle(art.articleId(), AUTHOR_ID,
                        new ReviewArticleRequest(TENANT_ID, ENV_ID, "Luis Romero", "APPROVE")));
        assertEquals("SELF_APPROVAL_FORBIDDEN", selfEx.getCode());

        var approved = service.reviewArticle(art.articleId(), REVIEWER_ID,
                new ReviewArticleRequest(TENANT_ID, ENV_ID, "Maya Chen", "APPROVE"));
        assertEquals("APPROVED", approved.status());

        // S12 Learning closure blocked without verification digest
        KnowledgeDomainException lrnEx = assertThrows(KnowledgeDomainException.class, () ->
                service.closeLearningItem(LEARNING_ID, new CloseLearningRequest(TENANT_ID, ENV_ID, "")));
        assertEquals("VERIFICATION_REQUIRED", lrnEx.getCode());

        var closed = service.closeLearningItem(LEARNING_ID, new CloseLearningRequest(TENANT_ID, ENV_ID, "sha256:canary-gate-verified"));
        assertEquals("CLOSED", closed.getFirst().status());

        // S13 Fault experiment auto-aborts when SLO drops below threshold
        var exp = service.runExperiment(new RunExperimentRequest(
                TENANT_ID, ENV_ID, "Inject 250ms Payment latency", "LATENCY",
                "urn:uacrf:svc:payment", 1, 98.0, 91.2
        ));
        assertEquals("ABORTED_BY_GUARDRAIL", exp.status());

        // Paper Section 10.5 Quantitative Shadow Model & Dynamical Ablations
        var bench = quantitative.runSection105Benchmark();
        assertEquals("SHADOW_NON_AUTHORITATIVE", bench.sampleShadowState().mode());
        assertEquals(4, bench.benchmarks().size());
        var fullUacrf = bench.benchmarks().getFirst();
        var baseline = bench.benchmarks().getLast();
        assertTrue(fullUacrf.effectiveResilience() > baseline.effectiveResilience());
        assertTrue(fullUacrf.mttdSeconds() < baseline.mttdSeconds());
        assertTrue(fullUacrf.mttrMinutes() < baseline.mttrMinutes());
        assertEquals(0.0, fullUacrf.harmfulActionRate());
        String csv = quantitative.toCsv(bench);
        assertTrue(csv.contains("variant,mttd_seconds,cascade_size_nodes"));
        assertTrue(csv.contains("Full UACRF"));

        // FR-ADP-001/002 AI Model Card & Gated Promotion
        var badModel = mlPromotionService.registerModelCard(AUTHOR_ID,
                new io.uacrf.core.knowledge.service.MlPromotionService.RegisterModelCardRequest(
                        TENANT_ID, ENV_ID, "experimental-drift-model", "v0.9", "XGBoost",
                        "Candidate anomaly predictor", "dataset://anom@v1",
                        new java.math.BigDecimal("0.22"), new java.math.BigDecimal("0.08"),
                        new java.math.BigDecimal("0.25"), "Static threshold fallback"));
        KnowledgeDomainException gateEx = assertThrows(KnowledgeDomainException.class, () ->
                mlPromotionService.promoteModel(badModel.modelCardId(), REVIEWER_ID, "BOUNDED_AUTOMATION"));
        assertEquals("PROMOTION_GATE_FAILED", gateEx.getCode());

        var goodModel = mlPromotionService.registerModelCard(AUTHOR_ID,
                new io.uacrf.core.knowledge.service.MlPromotionService.RegisterModelCardRequest(
                        TENANT_ID, ENV_ID, "calibrated-latency-predictor", "v2.0", "ONNX",
                        "Predict checkout saturation safely", "dataset://perf@v2",
                        new java.math.BigDecimal("0.04"), new java.math.BigDecimal("0.01"),
                        new java.math.BigDecimal("0.02"), "Deterministic rule fallback"));
        var promoted = mlPromotionService.promoteModel(goodModel.modelCardId(), REVIEWER_ID, "BOUNDED_AUTOMATION");
        assertEquals("BOUNDED_AUTOMATION", promoted.promotionStage());

        // FR-ADP-002 Automated drift-triggered demotion back to SHADOW
        var demoted = mlPromotionService.evaluateDriftAndAutoDemote(
                goodModel.modelCardId(), new java.math.BigDecimal("0.21"));
        assertEquals("SHADOW", demoted.promotionStage());

        // Dual-gated Keras 3 + Ray ML training toggle defaults to DISABLED
        var defaultPolicy = mlTrainingService.getTrainingPolicy(TENANT_ID, ENV_ID);
        assertEquals("DISABLED", defaultPolicy.effectiveMode());
        KnowledgeDomainException mlDisabledEx = assertThrows(KnowledgeDomainException.class, () ->
                mlTrainingService.triggerTrainingJob(AUTHOR_ID,
                        new io.uacrf.core.knowledge.service.MlTrainingOrchestrationService.TriggerTrainingRequest(
                                TENANT_ID, ENV_ID, "checkout-keras-forecaster", "v1.0",
                                "dataset://verified-windows@v1", "torch", 2, 10, null, null)));
        assertEquals("ML_TRAINING_DISABLED", mlDisabledEx.getCode());

        var updatedPolicy = mlTrainingService.updateTrainingPolicy(
                new io.uacrf.core.knowledge.service.MlTrainingOrchestrationService.UpdateTrainingPolicyRequest(
                        TENANT_ID, ENV_ID, true, "torch", 2, true),
                "Maya Chen");
        assertTrue(updatedPolicy.tenantToggleEnabled());
        assertEquals("DISABLED", updatedPolicy.effectiveMode());

        // Learn -> Adapt closed-loop proposal with separation of duties
        var proposal = adaptationService.proposeAdaptation(AUTHOR_ID,
                new io.uacrf.core.knowledge.service.AdaptationLifecycleService.ProposeAdaptationRequest(
                        TENANT_ID, ENV_ID, LEARNING_ID, "POLICY_THRESHOLD", "policies/baseline.rego#canary-min",
                        "Raise pre-rollout canary observation window after INC-v43",
                        null, "Luis Romero", REVIEWER_ID));
        assertEquals("PROPOSED", proposal.status());

        KnowledgeDomainException selfAdaptEx = assertThrows(KnowledgeDomainException.class, () ->
                adaptationService.decideAdaptation(proposal.proposalId(), AUTHOR_ID,
                        new io.uacrf.core.knowledge.service.AdaptationLifecycleService.DecideAdaptationRequest(
                                TENANT_ID, ENV_ID, "Luis Romero", "APPROVE", "Self approve")));
        assertEquals("SELF_APPROVAL_FORBIDDEN", selfAdaptEx.getCode());

        var approvedAdaptation = adaptationService.decideAdaptation(proposal.proposalId(), REVIEWER_ID,
                new io.uacrf.core.knowledge.service.AdaptationLifecycleService.DecideAdaptationRequest(
                        TENANT_ID, ENV_ID, "Maya Chen", "APPROVE", "Validated against INC-v43"));
        assertEquals("APPROVED", approvedAdaptation.status());
    }
}
