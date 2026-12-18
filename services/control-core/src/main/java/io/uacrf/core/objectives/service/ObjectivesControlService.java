package io.uacrf.core.objectives.service;

import io.uacrf.crypto.CanonicalJson;
import io.uacrf.core.objectives.api.ObjectivesDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class ObjectivesControlService {

    private static final Set<String> NON_QUALIFYING_SOURCES = Set.of(
            "SAMPLE_LOCAL", "KNOWLEDGE_DOC", "ADVISORY_DRAFT", "LLM_SUMMARY", "RUNBOOK"
    );

    private final ObjectivesRepository repository;
    private final CoreRuleEvaluator evaluator;

    public ObjectivesControlService(ObjectivesRepository repository, CoreRuleEvaluator evaluator) {
        this.repository = repository;
        this.evaluator = evaluator;
    }

    public List<ObjectiveDto> listObjectives(UUID tenantId, UUID environmentId) {
        return repository.listObjectives(tenantId, environmentId);
    }

    public List<RiskEvaluationDto> listRiskEvaluations(UUID tenantId, UUID environmentId) {
        return repository.listRiskEvaluations(tenantId, environmentId);
    }

    @Transactional
    public RiskEvaluationDto evaluateRisk(EvaluateRiskRequest req) {
        var verdict = evaluator.evaluate(req);
        Instant now = Instant.now();
        String timeStr = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC).format(now);

        double val = req.orderSuccessRatePct() != null ? req.orderSuccessRatePct() : 0.0;
        double delta = val - 94.0;
        String deltaText = String.format("%+.1f pp vs. baseline", delta);

        RiskEvaluationDto eval = new RiskEvaluationDto(
                UUID.randomUUID(), req.tenantId(), req.environmentId(), req.serviceCanonicalId(),
                req.serviceName(), req.journeyName(), req.ownerName(), verdict.riskState(),
                val, deltaText, verdict.triggeredRules(), verdict.summary(),
                List.of(new TimelineEventDto(timeStr, "Core rule evaluation -> " + verdict.riskState(), verdict.summary())),
                now
        );

        repository.insertRiskEvaluation(eval);
        repository.insertOutbox(
                req.tenantId(), req.environmentId(), "control.risk_state.evaluated",
                "RiskEvaluation", eval.evaluationId().toString(),
                UUID.randomUUID(), CanonicalJson.toJson(eval)
        );
        return eval;
    }

    @Transactional
    public RiskEvaluationDto evaluateFromTelemetry(EvaluateTelemetrySignalRequest req) {
        String sourceNorm = req.telemetrySource() != null ? req.telemetrySource().trim().toUpperCase(Locale.ROOT) : "";
        boolean forceStale = !req.evidenceQualified()
                || Boolean.TRUE.equals(req.telemetryStale())
                || NON_QUALIFYING_SOURCES.contains(sourceNorm);

        String resolvedJourney = req.journeyName();
        if (resolvedJourney == null || resolvedJourney.isBlank()) {
            resolvedJourney = repository.listObjectives(req.tenantId(), req.environmentId()).stream()
                    .filter(o -> req.serviceCanonicalId().equals(o.serviceCanonicalId()))
                    .map(ObjectiveDto::journeyName)
                    .findFirst()
                    .orElse("Customer Critical Journey");
        }
        String resolvedName = req.serviceName() != null && !req.serviceName().isBlank()
                ? req.serviceName()
                : prettifyCanonicalService(req.serviceCanonicalId());

        Double effectiveSuccess = req.successRatePct();
        if (effectiveSuccess == null && req.errorRatePct() != null) {
            effectiveSuccess = Math.max(0.0, Math.min(100.0, 100.0 - req.errorRatePct()));
        }

        return evaluateRisk(new EvaluateRiskRequest(
                req.tenantId(),
                req.environmentId(),
                req.serviceCanonicalId(),
                resolvedName,
                resolvedJourney,
                "Service Owner",
                effectiveSuccess,
                req.cpuSaturationPct(),
                req.securityAlertActive(),
                req.aiSafetyDriftDetected(),
                forceStale,
                req.computeHeadroomPct(),
                req.storageIopsSaturationPct(),
                req.networkPacketLossPct(),
                req.queueDeadLetterCount(),
                req.dbConnectionPoolPct()
        ));
    }

    private static String prettifyCanonicalService(String canonicalId) {
        String raw = canonicalId == null ? "service" : canonicalId.trim();
        int idx = raw.lastIndexOf(':');
        String tail = idx >= 0 && idx + 1 < raw.length() ? raw.substring(idx + 1) : raw;
        return tail.replace('-', ' ').trim();
    }
}
