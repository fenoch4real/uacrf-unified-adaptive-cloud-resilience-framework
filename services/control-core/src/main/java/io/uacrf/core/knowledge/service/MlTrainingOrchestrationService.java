package io.uacrf.core.knowledge.service;

import io.uacrf.core.knowledge.api.KnowledgeDomainException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Dual-gated ML training coordinator linking UACRF S08 governance with the optional
 * Python Keras 3 + Ray distributed trainer sidecar (FR-ADP-001/002).
 */
@Service
public class MlTrainingOrchestrationService {

    private static final Set<String> ALLOWED_BACKENDS = Set.of("torch", "jax", "tensorflow");

    private final JdbcTemplate jdbc;
    private final MlPromotionService mlPromotionService;
    private final RestClient trainerClient;
    private final boolean serverTrainingEnabled;
    private final String defaultKerasBackend;
    private final int defaultRayWorkers;

    public MlTrainingOrchestrationService(
            JdbcTemplate jdbc,
            MlPromotionService mlPromotionService,
            @Value("${uacrf.ml.training.enabled:false}") boolean serverTrainingEnabled,
            @Value("${uacrf.ml.training.trainer-base-url:http://localhost:8094}") String trainerBaseUrl,
            @Value("${uacrf.ml.training.default-keras-backend:torch}") String defaultKerasBackend,
            @Value("${uacrf.ml.training.default-ray-workers:2}") int defaultRayWorkers) {
        this.jdbc = jdbc;
        this.mlPromotionService = mlPromotionService;
        this.serverTrainingEnabled = serverTrainingEnabled;
        this.defaultKerasBackend = normalizeBackend(defaultKerasBackend);
        this.defaultRayWorkers = Math.max(1, Math.min(8, defaultRayWorkers));

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(60000);
        this.trainerClient = RestClient.builder().baseUrl(trainerBaseUrl).requestFactory(factory).build();
    }

    public TrainingPolicyDto getTrainingPolicy(UUID tenantId, UUID environmentId) {
        var rows = jdbc.query("""
                SELECT tenant_id, environment_id, tenant_toggle_enabled, keras_backend,
                       ray_workers, auto_demote_on_drift, updated_by, updated_at
                FROM knowledge.ml_training_policy
                WHERE tenant_id = ? AND environment_id = ?
                """, (rs, n) -> new TrainingPolicyDto(
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("environment_id", UUID.class),
                serverTrainingEnabled,
                rs.getBoolean("tenant_toggle_enabled"),
                effectiveMode(serverTrainingEnabled, rs.getBoolean("tenant_toggle_enabled")),
                rs.getString("keras_backend"),
                rs.getInt("ray_workers"),
                rs.getBoolean("auto_demote_on_drift"),
                rs.getString("updated_by"),
                rs.getTimestamp("updated_at").toInstant()
        ), tenantId, environmentId);

        if (rows.isEmpty()) {
            return new TrainingPolicyDto(
                    tenantId, environmentId,
                    serverTrainingEnabled, false,
                    effectiveMode(serverTrainingEnabled, false),
                    defaultKerasBackend, defaultRayWorkers,
                    true, "system-default", Instant.now()
            );
        }
        return rows.getFirst();
    }

    @Transactional
    public TrainingPolicyDto updateTrainingPolicy(UpdateTrainingPolicyRequest req, String actorName) {
        String backend = normalizeBackend(req.kerasBackend());
        int workers = req.rayWorkers() != null ? req.rayWorkers() : defaultRayWorkers;
        boolean autoDemote = req.autoDemoteOnDrift() == null || req.autoDemoteOnDrift();
        String updater = actorName != null && !actorName.isBlank() ? actorName : "platform-operator";

        jdbc.update("""
                INSERT INTO knowledge.ml_training_policy (
                    tenant_id, environment_id, tenant_toggle_enabled, keras_backend,
                    ray_workers, auto_demote_on_drift, updated_by, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id, environment_id) DO UPDATE SET
                    tenant_toggle_enabled = EXCLUDED.tenant_toggle_enabled,
                    keras_backend = EXCLUDED.keras_backend,
                    ray_workers = EXCLUDED.ray_workers,
                    auto_demote_on_drift = EXCLUDED.auto_demote_on_drift,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = now()
                """, req.tenantId(), req.environmentId(), req.enabled(), backend, workers, autoDemote, updater);
        return getTrainingPolicy(req.tenantId(), req.environmentId());
    }

    public List<TrainingJobDto> listTrainingJobs(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT * FROM knowledge.ml_training_job
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY created_at DESC
                """, (rs, n) -> {
            Timestamp completedTs = rs.getTimestamp("completed_at");
            return new TrainingJobDto(
                    rs.getObject("job_id", UUID.class),
                    rs.getObject("tenant_id", UUID.class),
                    rs.getObject("environment_id", UUID.class),
                    rs.getString("model_name"),
                    rs.getString("model_version"),
                    rs.getString("keras_backend"),
                    rs.getInt("ray_workers"),
                    rs.getInt("epochs"),
                    rs.getString("dataset_ref"),
                    rs.getString("status"),
                    rs.getString("framework"),
                    rs.getBigDecimal("calibration_brier"),
                    rs.getBigDecimal("fairness_gap"),
                    rs.getBigDecimal("drift_score"),
                    rs.getString("checkpoint_uri"),
                    rs.getObject("model_card_id", UUID.class),
                    rs.getObject("requested_by", UUID.class),
                    rs.getTimestamp("created_at").toInstant(),
                    completedTs != null ? completedTs.toInstant() : null
            );
        }, tenantId, environmentId);
    }

    @Transactional
    public TrainingJobDto triggerTrainingJob(UUID actorId, TriggerTrainingRequest req) {
        TrainingPolicyDto policy = getTrainingPolicy(req.tenantId(), req.environmentId());
        if (!"EFFECTIVE_ENABLED".equals(policy.effectiveMode())) {
            throw new KnowledgeDomainException(HttpStatus.FORBIDDEN, "ML_TRAINING_DISABLED",
                    "Keras + Ray ML training is disabled (effectiveMode=" + policy.effectiveMode()
                            + "). Enable both UACRF_ML_TRAINING_ENABLED=true and the tenant training toggle.");
        }
        String datasetRef = req.datasetRef().trim();
        String lowerRef = datasetRef.toLowerCase();
        if (lowerRef.contains("synthetic_fallback") || lowerRef.contains("llm_summary") || lowerRef.contains("runbook")) {
            throw new KnowledgeDomainException(HttpStatus.UNPROCESSABLE_ENTITY, "SYNTHETIC_FALLBACK_FORBIDDEN",
                    "Training dataset reference must originate from verified telemetry, never synthetic fallback.");
        }

        String backend = req.kerasBackend() != null && !req.kerasBackend().isBlank()
                ? normalizeBackend(req.kerasBackend())
                : policy.kerasBackend();
        int workers = req.rayWorkers() != null ? req.rayWorkers() : policy.rayWorkers();
        int epochs = req.epochs() != null ? req.epochs() : 12;

        UUID jobId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO knowledge.ml_training_job (
                    job_id, tenant_id, environment_id, model_name, model_version,
                    keras_backend, ray_workers, epochs, dataset_ref, status, requested_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'RUNNING', ?)
                """, jobId, req.tenantId(), req.environmentId(), req.modelName().trim(),
                req.modelVersion().trim(), backend, workers, epochs, datasetRef, actorId);

        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> trainerResp = trainerClient.post()
                    .uri("/v1/train")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "tenant_id", req.tenantId().toString(),
                            "environment_id", req.environmentId().toString(),
                            "model_name", req.modelName().trim(),
                            "model_version", req.modelVersion().trim(),
                            "dataset_ref", datasetRef,
                            "keras_backend", backend,
                            "ray_workers", workers,
                            "epochs", epochs
                    ))
                    .retrieve()
                    .body(Map.class);

            if (trainerResp == null) {
                throw new KnowledgeDomainException(HttpStatus.BAD_GATEWAY, "TRAINER_EMPTY_RESPONSE",
                        "Keras + Ray trainer returned an empty response.");
            }
            return recordCompletedJob(jobId, actorId, req.tenantId(), req.environmentId(),
                    req.modelName().trim(), req.modelVersion().trim(),
                    backend, workers, epochs, datasetRef,
                    String.valueOf(trainerResp.getOrDefault("framework", "Keras 3 (" + backend + ") + Ray")),
                    String.valueOf(trainerResp.getOrDefault("training_dataset_ref", datasetRef)),
                    new BigDecimal(String.valueOf(trainerResp.get("calibration_brier"))),
                    new BigDecimal(String.valueOf(trainerResp.get("fairness_gap"))),
                    new BigDecimal(String.valueOf(trainerResp.get("drift_score"))),
                    String.valueOf(trainerResp.getOrDefault("checkpoint_uri", "")),
                    req.purpose(), req.fallbackStrategy());
        } catch (KnowledgeDomainException kde) {
            throw kde;
        } catch (Exception ex) {
            jdbc.update("UPDATE knowledge.ml_training_job SET status = 'FAILED', completed_at = now() WHERE job_id = ?", jobId);
            throw new KnowledgeDomainException(HttpStatus.BAD_GATEWAY, "ML_TRAINER_UNREACHABLE",
                    "Failed to dispatch job to Keras + Ray trainer sidecar: " + ex.getMessage());
        }
    }

    @Transactional
    public TrainingJobDto completeTrainingJob(UUID jobId, UUID actorId, CompleteTrainingJobRequest req) {
        var existing = jdbc.queryForList("SELECT * FROM knowledge.ml_training_job WHERE job_id = ?", jobId);
        if (existing.isEmpty()) {
            throw new KnowledgeDomainException(HttpStatus.NOT_FOUND, "TRAINING_JOB_NOT_FOUND", "Training job not found.");
        }
        Map<String, Object> row = existing.getFirst();
        return recordCompletedJob(
                jobId,
                actorId,
                (UUID) row.get("tenant_id"),
                (UUID) row.get("environment_id"),
                String.valueOf(row.get("model_name")),
                String.valueOf(row.get("model_version")),
                String.valueOf(row.get("keras_backend")),
                ((Number) row.get("ray_workers")).intValue(),
                ((Number) row.get("epochs")).intValue(),
                String.valueOf(row.get("dataset_ref")),
                req.framework(),
                req.trainingDatasetRef(),
                req.calibrationBrier(),
                req.fairnessGap(),
                req.driftScore(),
                req.checkpointUri(),
                req.purpose(),
                req.fallbackStrategy()
        );
    }

    /**
     * Queries the optional Ray Serve Keras 3 shadow predictor while enforcing the dual-gate toggle
     * and preserving strictly SHADOW_NON_AUTHORITATIVE posture (ADR-002).
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> predictShadowViaRayServe(ShadowPredictRequest req) {
        TrainingPolicyDto policy = getTrainingPolicy(req.tenantId(), req.environmentId());
        if (!"EFFECTIVE_ENABLED".equals(policy.effectiveMode())) {
            throw new KnowledgeDomainException(HttpStatus.FORBIDDEN, "ML_TRAINING_DISABLED",
                    "Ray Serve shadow scoring is disabled (effectiveMode=" + policy.effectiveMode() + ").");
        }
        try {
            Map<String, Object> resp = trainerClient.post()
                    .uri("/v1/serve/predict")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("model_name", req.modelName().trim(), "features", req.features()))
                    .retrieve()
                    .body(Map.class);
            if (resp == null) {
                throw new KnowledgeDomainException(HttpStatus.BAD_GATEWAY, "RAY_SERVE_EMPTY",
                        "Ray Serve returned an empty prediction response.");
            }
            return resp;
        } catch (KnowledgeDomainException kde) {
            throw kde;
        } catch (Exception ex) {
            throw new KnowledgeDomainException(HttpStatus.BAD_GATEWAY, "RAY_SERVE_UNREACHABLE",
                    "Failed to query Ray Serve shadow deployment: " + ex.getMessage());
        }
    }

    private TrainingJobDto recordCompletedJob(
            UUID jobId, UUID actorId, UUID tenantId, UUID environmentId,
            String modelName, String modelVersion, String backend, int workers, int epochs,
            String rawDatasetRef, String framework, String datasetRef,
            BigDecimal brier, BigDecimal fairnessGap, BigDecimal driftScore,
            String checkpointUri, String purpose, String fallbackStrategy) {
        String effectivePurpose = purpose != null && !purpose.isBlank()
                ? purpose
                : "Keras 3 + Ray distributed resilience anomaly & outage forecaster (SHADOW mode)";
        String effectiveFallback = fallbackStrategy != null && !fallbackStrategy.isBlank()
                ? fallbackStrategy
                : "Deterministic S05 CoreRuleEvaluator rules if Brier > 0.12 or drift > 0.15";

        var card = mlPromotionService.registerModelCard(actorId,
                new MlPromotionService.RegisterModelCardRequest(
                        tenantId, environmentId, modelName, modelVersion,
                        framework, effectivePurpose, datasetRef,
                        brier, fairnessGap, driftScore, effectiveFallback));

        jdbc.update("""
                UPDATE knowledge.ml_training_job
                SET status = 'COMPLETED', framework = ?, calibration_brier = ?, fairness_gap = ?,
                    drift_score = ?, checkpoint_uri = ?, model_card_id = ?, completed_at = now()
                WHERE job_id = ?
                """, framework, brier, fairnessGap, driftScore, checkpointUri, card.modelCardId(), jobId);

        Instant now = Instant.now();
        return new TrainingJobDto(
                jobId, tenantId, environmentId, modelName, modelVersion, backend, workers, epochs,
                rawDatasetRef, "COMPLETED", framework, brier, fairnessGap, driftScore, checkpointUri,
                card.modelCardId(), actorId, now, now);
    }

    private static String effectiveMode(boolean serverEnabled, boolean tenantEnabled) {
        return serverEnabled && tenantEnabled ? "EFFECTIVE_ENABLED" : "DISABLED";
    }

    private static String normalizeBackend(String backend) {
        String b = backend == null || backend.isBlank() ? "torch" : backend.trim().toLowerCase();
        if (!ALLOWED_BACKENDS.contains(b)) {
            throw new KnowledgeDomainException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_KERAS_BACKEND",
                    "Keras backend must be one of torch, jax, tensorflow.");
        }
        return b;
    }

    public record TrainingPolicyDto(
            UUID tenantId, UUID environmentId,
            boolean serverToggleEnabled, boolean tenantToggleEnabled, String effectiveMode,
            String kerasBackend, int rayWorkers, boolean autoDemoteOnDrift,
            String updatedBy, Instant updatedAt
    ) {
    }

    public record UpdateTrainingPolicyRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            boolean enabled,
            String kerasBackend,
            @Min(1) @Max(8) Integer rayWorkers,
            Boolean autoDemoteOnDrift
    ) {
    }

    public record TriggerTrainingRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String modelName,
            @NotBlank String modelVersion,
            @NotBlank String datasetRef,
            String kerasBackend,
            @Min(1) @Max(8) Integer rayWorkers,
            @Min(1) @Max(100) Integer epochs,
            String purpose,
            String fallbackStrategy
    ) {
    }

    public record CompleteTrainingJobRequest(
            @NotBlank String framework,
            @NotBlank String trainingDatasetRef,
            @NotNull BigDecimal calibrationBrier,
            @NotNull BigDecimal fairnessGap,
            @NotNull BigDecimal driftScore,
            String checkpointUri,
            String purpose,
            String fallbackStrategy
    ) {
    }

    public record TrainingJobDto(
            UUID jobId, UUID tenantId, UUID environmentId,
            String modelName, String modelVersion, String kerasBackend,
            int rayWorkers, int epochs, String datasetRef, String status,
            String framework, BigDecimal calibrationBrier, BigDecimal fairnessGap,
            BigDecimal driftScore, String checkpointUri, UUID modelCardId,
            UUID requestedBy, Instant createdAt, Instant completedAt
    ) {
    }

    public record ShadowPredictRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String modelName,
            @NotNull Map<String, Double> features
    ) {
    }
}
