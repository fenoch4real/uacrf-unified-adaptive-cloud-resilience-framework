package io.uacrf.core.knowledge;

import com.sun.net.httpserver.HttpServer;
import io.uacrf.core.knowledge.api.KnowledgeDomainException;
import io.uacrf.core.knowledge.service.MlPromotionService;
import io.uacrf.core.knowledge.service.MlTrainingOrchestrationService;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MlTrainingOrchestrationUnitTest {

    @Test
    void dispatchesKerasRayTrainingWhenDualToggleEnabledAndRegistersShadowCard() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/train", exchange -> {
            byte[] payload = """
                    {
                      "model_name": "resilience-keras-forecaster",
                      "model_version": "v3.15",
                      "framework": "Keras 3.15.1 (torch) + Ray 2.60.1 [Data/Tune/Train/Serve]",
                      "training_dataset_ref": "dataset://verified-q4#sha256:deadbeef",
                      "calibration_brier": 0.045,
                      "fairness_gap": 0.015,
                      "drift_score": 0.032,
                      "checkpoint_uri": "/tmp/uacrf-ml-artifacts/resilience-keras-forecaster-v3.15.keras"
                    }
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(payload);
            }
        });
        server.createContext("/v1/serve/predict", exchange -> {
            byte[] payload = """
                    {
                      "model_name": "resilience-keras-forecaster",
                      "incident_probability": 0.87,
                      "shadow_risk_hint": "CRITICAL",
                      "mode": "SHADOW_NON_AUTHORITATIVE"
                    }
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, payload.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(payload);
            }
        });
        server.start();

        try {
            UUID tenantId = UUID.fromString("11111111-1111-7111-8111-111111111111");
            UUID envId = UUID.fromString("22222222-2222-7222-8222-222222222222");
            UUID actorId = UUID.fromString("33333333-3333-7333-8333-333333333301");
            UUID cardId = UUID.fromString("99991111-1111-7111-8111-111111111101");

            JdbcTemplate jdbc = mock(JdbcTemplate.class);
            MlPromotionService promotionService = mock(MlPromotionService.class);

            var enabledPolicy = new MlTrainingOrchestrationService.TrainingPolicyDto(
                    tenantId, envId, true, true, "EFFECTIVE_ENABLED",
                    "torch", 2, true, "Maya Chen", Instant.now());

            when(jdbc.query(contains("ml_training_policy"), any(RowMapper.class), eq(tenantId), eq(envId)))
                    .thenReturn(List.of(enabledPolicy));

            when(promotionService.registerModelCard(eq(actorId), any()))
                    .thenReturn(new MlPromotionService.ModelCardDto(
                            cardId, tenantId, envId, "resilience-keras-forecaster", "v3.15",
                            "Keras 3.15.1 (torch) + Ray 2.60.1 [Data/Tune/Train/Serve]", "Forecast outages",
                            "dataset://verified-q4#sha256:deadbeef",
                            new BigDecimal("0.045"), new BigDecimal("0.015"), new BigDecimal("0.032"),
                            "Fallback to S05", "SHADOW", actorId, null, "sha256:card", Instant.now()));

            when(jdbc.query(contains("ml_training_job"), any(RowMapper.class), eq(tenantId), eq(envId)))
                    .thenAnswer(inv -> List.of(new MlTrainingOrchestrationService.TrainingJobDto(
                            UUID.randomUUID(), tenantId, envId, "resilience-keras-forecaster", "v3.15",
                            "torch", 2, 12, "dataset://verified-q4", "COMPLETED",
                            "Keras 3.15.1 (torch) + Ray 2.60.1 [Data/Tune/Train/Serve]",
                            new BigDecimal("0.045"), new BigDecimal("0.015"), new BigDecimal("0.032"),
                            "/tmp/uacrf-ml-artifacts/resilience-keras-forecaster-v3.15.keras",
                            cardId, actorId, Timestamp.from(Instant.now()).toInstant(), Instant.now())));

            MlTrainingOrchestrationService service = new MlTrainingOrchestrationService(
                    jdbc, promotionService, true,
                    "http://127.0.0.1:" + server.getAddress().getPort(), "torch", 2);

            var job = service.triggerTrainingJob(actorId,
                    new MlTrainingOrchestrationService.TriggerTrainingRequest(
                            tenantId, envId, "resilience-keras-forecaster", "v3.15",
                            "dataset://verified-q4", "torch", 2, 12, null, null));

            assertEquals("COMPLETED", job.status());
            assertEquals("Keras 3.15.1 (torch) + Ray 2.60.1 [Data/Tune/Train/Serve]", job.framework());
            assertEquals(cardId, job.modelCardId());

            var shadowPred = service.predictShadowViaRayServe(
                    new MlTrainingOrchestrationService.ShadowPredictRequest(
                            tenantId, envId, "resilience-keras-forecaster",
                            java.util.Map.of("app_error_burn", 0.92)));
            assertEquals("SHADOW_NON_AUTHORITATIVE", shadowPred.get("mode"));
            assertEquals("CRITICAL", shadowPred.get("shadow_risk_hint"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void rejectsTrainingWhenServerToggleFalse() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        MlPromotionService promotionService = mock(MlPromotionService.class);
        UUID tenantId = UUID.randomUUID();
        UUID envId = UUID.randomUUID();

        when(jdbc.query(contains("ml_training_policy"), any(RowMapper.class), eq(tenantId), eq(envId)))
                .thenReturn(List.of());

        MlTrainingOrchestrationService service = new MlTrainingOrchestrationService(
                jdbc, promotionService, false, "http://127.0.0.1:8094", "torch", 2);

        KnowledgeDomainException ex = assertThrows(KnowledgeDomainException.class, () ->
                service.triggerTrainingJob(UUID.randomUUID(),
                        new MlTrainingOrchestrationService.TriggerTrainingRequest(
                                tenantId, envId, "m1", "v1", "dataset://clean",
                                "torch", 2, 8, null, null)));
        assertEquals("ML_TRAINING_DISABLED", ex.getCode());
    }
}
