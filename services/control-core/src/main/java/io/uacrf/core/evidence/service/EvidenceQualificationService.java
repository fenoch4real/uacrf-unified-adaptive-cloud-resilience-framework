package io.uacrf.core.evidence.service;

import io.uacrf.crypto.CanonicalJson;
import io.uacrf.core.evidence.api.EvidenceDomainException;
import io.uacrf.core.evidence.api.EvidenceDtos.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class EvidenceQualificationService {

    private static final Set<String> NON_QUALIFYING_SOURCES = Set.of(
            "SAMPLE_LOCAL", "SAMPLE_ONLY", "SYNTHETIC", "SYNTHETIC_FALLBACK",
            "MOCK", "UNKNOWN", "KNOWLEDGE_DOC", "ADVISORY_DRAFT", "LLM_SUMMARY", "RUNBOOK"
    );

    private final EvidenceRepository repository;
    private final QualificationEngine engine;
    private final ObjectLockWormClient s3WormClient;
    private final boolean forwardToObjectives;
    private RestClient objectivesClient;

    public EvidenceQualificationService(EvidenceRepository repository,
                                        QualificationEngine engine,
                                        ObjectLockWormClient s3WormClient) {
        this(repository, engine, s3WormClient, "http://localhost:8088", false);
    }

    @Autowired
    public EvidenceQualificationService(
            EvidenceRepository repository,
            QualificationEngine engine,
            ObjectLockWormClient s3WormClient,
            @Value("${uacrf.evidence.objectives-base-url:http://localhost:8088}") String objectivesBaseUrl,
            @Value("${uacrf.evidence.forward-to-objectives:false}") boolean forwardToObjectives) {
        this.repository = repository;
        this.engine = engine;
        this.s3WormClient = s3WormClient;
        this.forwardToObjectives = forwardToObjectives;
        this.objectivesClient = RestClient.builder().baseUrl(objectivesBaseUrl).build();
    }

    public void setObjectivesRestClientForTesting(RestClient customClient) {
        this.objectivesClient = customClient;
    }

    public List<EvidencePackageDto> listPackages(UUID tenantId, UUID environmentId) {
        return repository.listPackages(tenantId, environmentId);
    }

    public EvidencePackageDto getPackage(UUID tenantId, UUID environmentId, UUID packageId) {
        return repository.findPackage(tenantId, environmentId, packageId)
                .orElseThrow(() -> new EvidenceDomainException(
                        HttpStatus.NOT_FOUND, "EVIDENCE_PACKAGE_NOT_FOUND", "Evidence package not found"));
    }

    public Map<String, Object> verifyBlobMetadata(UUID tenantId, String objectKey) {
        return repository.findImmutableBlob(tenantId, objectKey)
                .orElseThrow(() -> new EvidenceDomainException(
                        HttpStatus.NOT_FOUND, "WORM_BLOB_NOT_FOUND", "Immutable evidence blob not found: " + objectKey));
    }

    @Transactional
    public EvidencePackageDto submitEvidence(UUID packageId, SubmitEvidenceRequest req) {
        EvidencePackageDto pkg = getPackage(req.tenantId(), req.environmentId(), packageId);
        var verdict = engine.qualify(
                req.itemKey(), req.sourceKind(), pkg.graphRevision(), req.graphRevision(), req.ttlSeconds(), req.rawPayload()
        );

        String payloadJson = CanonicalJson.toJson(req.rawPayload() != null ? req.rawPayload() : Map.of("detail", req.detailNote()));
        String s3Key = req.tenantId() + "/evidence/" + packageId + "/" + req.itemKey() + "/" + verdict.sha256Digest().substring(0, 12) + ".json";
        String objectKey = "worm://" + s3Key;
        repository.storeImmutableBlob(req.tenantId(), objectKey, verdict.sha256Digest(), payloadJson);
        s3WormClient.storeWormObject(s3Key, payloadJson, verdict.sha256Digest());

        Instant now = Instant.now();
        int ttl = req.ttlSeconds() != null && req.ttlSeconds() > 0 ? req.ttlSeconds() : 3600;
        repository.updateItem(
                packageId,
                req.itemKey(),
                req.sourceKind(),
                verdict.availabilityStatus(),
                verdict.qualificationState(),
                verdict.freshnessState(),
                req.detailNote(),
                objectKey,
                verdict.sha256Digest(),
                req.graphRevision(),
                now,
                now.plus(ttl, ChronoUnit.SECONDS)
        );

        List<EvidenceItemDto> updatedItems = repository.listItems(packageId);
        boolean allQualified = updatedItems.stream()
                .filter(EvidenceItemDto::requiredForRecovery)
                .allMatch(i -> "QUALIFIED".equals(i.qualificationState()));

        repository.updatePackageStatus(
                packageId,
                allQualified ? "COMPLETE" : "MISSING_REQUIRED",
                allQualified ? "QUALIFIED" : "UNKNOWN"
        );

        EvidencePackageDto refreshed = getPackage(req.tenantId(), req.environmentId(), packageId);
        repository.insertOutbox(
                req.tenantId(), req.environmentId(),
                "evidence.item.qualified", "EvidencePackage", packageId.toString(),
                UUID.randomUUID(), CanonicalJson.toJson(refreshed)
        );
        return refreshed;
    }

    public List<AiDependencyEvidenceDto> listAiEvidence(UUID tenantId, UUID environmentId, String serviceCanonicalId) {
        return repository.listAiEvidence(tenantId, environmentId, serviceCanonicalId);
    }

    @Transactional
    public List<AiDependencyEvidenceDto> qualifyAiAspect(UpdateAiEvidenceRequest req) {
        if ("KNOWLEDGE_DOC".equalsIgnoreCase(req.sourceKind()) || "ADVISORY_DRAFT".equalsIgnoreCase(req.sourceKind())) {
            throw new EvidenceDomainException(
                    HttpStatus.UNPROCESSABLE_ENTITY,
                    "SYNTHETIC_FALLBACK_FORBIDDEN",
                    "Reference knowledge cannot replace empirical AI quality, subgroup safety, or fallback tests."
            );
        }
        repository.updateAiAspect(
                req.tenantId(), req.environmentId(), req.serviceCanonicalId(),
                req.aspectKey(), "OBSERVED", req.currentValue(), "QUALIFIED", Instant.now()
        );
        return repository.listAiEvidence(req.tenantId(), req.environmentId(), req.serviceCanonicalId());
    }

    public ExportedDraftBundle exportPackage(UUID tenantId, UUID environmentId, UUID packageId) {
        EvidencePackageDto pkg = getPackage(tenantId, environmentId, packageId);
        List<String> limitations = new ArrayList<>();
        for (EvidenceItemDto item : pkg.items()) {
            if (!"QUALIFIED".equals(item.qualificationState())) {
                limitations.add(item.itemLabel() + " is " + item.qualificationState() + ": " + item.detailNote());
            }
        }
        String exportKind = "COMPLETE".equals(pkg.completenessStatus()) ? "FINAL_QUALIFIED_RECORD" : "DRAFT_WITH_DISCLOSURES";
        String bundleHash = CanonicalJson.digestObject(Map.of(
                "packageId", pkg.packageId().toString(),
                "exportKind", exportKind,
                "limitations", limitations,
                "items", pkg.items()
        ));
        return new ExportedDraftBundle(
                pkg.packageId(), exportKind, pkg.completenessStatus(), pkg.recoveryReadiness(),
                bundleHash, limitations, pkg, Instant.now()
        );
    }

    @Transactional
    public TelemetryBatchQualificationResult ingestTelemetryBatch(QualifyTelemetryBatchRequest req) {
        List<TelemetrySignalInput> inputs = req.observations() != null ? req.observations() : List.of();
        int qualifiedCount = 0;
        int skippedCount = 0;

        Map<String, List<TelemetrySignalInput>> byService = new LinkedHashMap<>();
        for (TelemetrySignalInput sig : inputs) {
            String source = sig.telemetrySource() != null ? sig.telemetrySource().trim().toUpperCase(Locale.ROOT) : "UNKNOWN";
            if (NON_QUALIFYING_SOURCES.contains(source) || sig.subjectCanonicalId() == null || sig.subjectCanonicalId().isBlank()) {
                skippedCount++;
                continue;
            }
            String canonical = sig.subjectCanonicalId().trim();
            qualifiedCount++;
            String svcKey = canonical.startsWith("urn:uacrf:svc:") ? canonical : null;
            if (svcKey != null) {
                byService.computeIfAbsent(svcKey, k -> new ArrayList<>()).add(sig);
            }
        }

        int packagesUpdated = 0;
        int riskTriggered = 0;
        Instant now = Instant.now();

        for (var entry : byService.entrySet()) {
            String svcCanonicalId = entry.getKey();
            List<TelemetrySignalInput> svcSignals = entry.getValue();
            EvidencePackageDto pkg = repository.findLatestPackageByService(req.tenantId(), req.environmentId(), svcCanonicalId)
                    .orElseGet(() -> repository.createLiveStreamPackage(
                            req.tenantId(), req.environmentId(), svcCanonicalId, prettifyServiceName(svcCanonicalId)));

            String batchJson = CanonicalJson.toJson(Map.of(
                    "tenantId", req.tenantId().toString(),
                    "environmentId", req.environmentId().toString(),
                    "serviceCanonicalId", svcCanonicalId,
                    "signals", svcSignals
            ));
            String batchDigest = CanonicalJson.digestObject(Map.of(
                    "packageId", pkg.packageId().toString(),
                    "count", svcSignals.size(),
                    "firstDigest", svcSignals.getFirst().rawDigest() != null ? svcSignals.getFirst().rawDigest() : batchJson
            ));
            String s3Key = req.tenantId() + "/telemetry-batch/" + pkg.packageId() + "/" + batchDigest.substring(0, 12) + ".json";
            String objectKey = "worm://" + s3Key;
            repository.storeImmutableBlob(req.tenantId(), objectKey, batchDigest, batchJson);
            s3WormClient.storeWormObject(s3Key, batchJson, batchDigest);

            TelemetrySignalInput latest = svcSignals.getLast();
            String sourceKind = latest.telemetrySource() != null ? latest.telemetrySource() : "LIVE_TELEMETRY";
            String detailNote = svcSignals.size() + " live signal(s) qualified (" + latest.metricName()
                    + (latest.metricValue() != null ? "=" + latest.metricValue() : "") + ").";
            if (detailNote.length() > 250) {
                detailNote = detailNote.substring(0, 247) + "...";
            }
            repository.upsertStreamTelemetryItem(
                    pkg.packageId(), req.tenantId(), req.environmentId(),
                    "error_rate_telemetry", "Live error & runtime telemetry", sourceKind,
                    "QUALIFIED", "CURRENT", detailNote, objectKey, batchDigest,
                    pkg.graphRevision(), now, now.plus(3600, ChronoUnit.SECONDS)
            );
            packagesUpdated++;

            repository.insertOutbox(
                    req.tenantId(), req.environmentId(),
                    "evidence.telemetry.qualified", "EvidencePackage", pkg.packageId().toString(),
                    UUID.randomUUID(), CanonicalJson.toJson(Map.of(
                            "serviceCanonicalId", svcCanonicalId,
                            "packageId", pkg.packageId(),
                            "qualifiedSignals", svcSignals.size(),
                            "objectKey", objectKey,
                            "sha256", batchDigest
                    ))
            );

            if (forwardToObjectives) {
                riskTriggered += forwardSignalsToObjectives(req.tenantId(), req.environmentId(), svcCanonicalId, pkg.serviceName(), pkg.journeyName(), sourceKind, svcSignals);
            }
        }

        return new TelemetryBatchQualificationResult(
                inputs.size(), qualifiedCount, skippedCount, packagesUpdated, riskTriggered
        );
    }

    private int forwardSignalsToObjectives(
            UUID tenantId, UUID environmentId, String svcCanonicalId,
            String serviceName, String journeyName, String sourceKind,
            List<TelemetrySignalInput> signals) {
        Double errorRatePct = null;
        Double successRatePct = null;
        Double cpuSaturationPct = null;
        Double networkPacketLossPct = null;
        Integer dlqCount = null;
        Double dbPoolPct = null;
        boolean securityAlert = false;
        boolean aiDrift = false;

        for (TelemetrySignalInput s : signals) {
            String metric = s.metricName() != null ? s.metricName().toLowerCase(Locale.ROOT) : "";
            String sigType = s.signalType() != null ? s.signalType().toLowerCase(Locale.ROOT) : "";
            String sev = s.severity() != null ? s.severity().toUpperCase(Locale.ROOT) : "";
            Double val = s.metricValue();

            if (val != null) {
                if (metric.contains("error") || metric.contains("5xx") || metric.contains("fail")) {
                    errorRatePct = val;
                } else if (metric.contains("success") || metric.contains("avail")) {
                    successRatePct = val;
                } else if (metric.contains("cpu") || metric.contains("saturation")) {
                    cpuSaturationPct = val;
                } else if (metric.contains("packet")) {
                    networkPacketLossPct = val;
                } else if (metric.contains("dlq") || metric.contains("dead_letter")) {
                    dlqCount = val.intValue();
                } else if (metric.contains("db") && metric.contains("pool")) {
                    dbPoolPct = val;
                }
            }
            if ((sigType.contains("sec") || metric.contains("iam") || metric.contains("auth"))
                    && ("CRITICAL".equals(sev) || "HIGH".equals(sev))) {
                securityAlert = true;
            }
            if ((sigType.contains("ai") || metric.contains("drift"))
                    && ("CRITICAL".equals(sev) || "HIGH".equals(sev) || "ELEVATED".equals(sev))) {
                aiDrift = true;
            }
        }

        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", environmentId);
            body.put("serviceCanonicalId", svcCanonicalId);
            body.put("serviceName", serviceName);
            body.put("journeyName", journeyName);
            body.put("telemetrySource", sourceKind);
            body.put("evidenceQualified", true);
            if (errorRatePct != null) {
                body.put("errorRatePct", errorRatePct);
            }
            if (successRatePct != null) {
                body.put("successRatePct", successRatePct);
            }
            if (cpuSaturationPct != null) {
                body.put("cpuSaturationPct", cpuSaturationPct);
            }
            if (securityAlert) {
                body.put("securityAlertActive", true);
            }
            if (aiDrift) {
                body.put("aiSafetyDriftDetected", true);
            }
            if (networkPacketLossPct != null) {
                body.put("networkPacketLossPct", networkPacketLossPct);
            }
            if (dlqCount != null) {
                body.put("queueDeadLetterCount", dlqCount);
            }
            if (dbPoolPct != null) {
                body.put("dbConnectionPoolPct", dbPoolPct);
            }
            objectivesClient.post().uri("/v1/control/evaluate-telemetry")
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
            return 1;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private static String prettifyServiceName(String canonicalId) {
        String raw = canonicalId == null ? "service" : canonicalId.trim();
        int idx = raw.lastIndexOf(':');
        return idx >= 0 && idx + 1 < raw.length() ? raw.substring(idx + 1) : raw;
    }
}
