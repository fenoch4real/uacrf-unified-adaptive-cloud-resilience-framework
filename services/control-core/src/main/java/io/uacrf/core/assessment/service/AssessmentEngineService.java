package io.uacrf.core.assessment.service;

import com.nimbusds.jose.jwk.RSAKey;
import io.uacrf.core.assessment.api.AssessmentDomainException;
import io.uacrf.core.assessment.api.AssessmentDtos.*;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.crypto.EnvelopeSigner;
import io.uacrf.core.graph.GraphTopologyQuery;
import io.uacrf.core.reporting.MeteringRecorder;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class AssessmentEngineService {

    private static final String ENVELOPE_AUDIENCE = "uacrf-replay-verifier";

    private final AssessmentRepository repository;
    private final PathIndependenceCertifier certifier;
    private final GraphTopologyQuery graphTopologyQuery;
    private final MeteringRecorder meteringRecorder;
    private final RSAKey rsaKey;
    private final EnvelopeSigner signer;

    public AssessmentEngineService(AssessmentRepository repository, PathIndependenceCertifier certifier) {
        this(repository, certifier, "", "", false, false, (GraphTopologyQuery) null, (MeteringRecorder) null);
    }

    public AssessmentEngineService(
            AssessmentRepository repository,
            PathIndependenceCertifier certifier,
            String signingKeyPem,
            String signingKeyPath,
            boolean fipsMode,
            boolean requirePersistentKey) {
        this(repository, certifier, signingKeyPem, signingKeyPath, fipsMode, requirePersistentKey,
                (GraphTopologyQuery) null, (MeteringRecorder) null);
    }

    public AssessmentEngineService(
            AssessmentRepository repository,
            PathIndependenceCertifier certifier,
            String signingKeyPem,
            String signingKeyPath,
            boolean fipsMode,
            boolean requirePersistentKey,
            GraphTopologyQuery graphTopologyQuery) {
        this(repository, certifier, signingKeyPem, signingKeyPath, fipsMode, requirePersistentKey,
                graphTopologyQuery, (MeteringRecorder) null);
    }

    @Autowired
    public AssessmentEngineService(
            AssessmentRepository repository,
            PathIndependenceCertifier certifier,
            @Value("${uacrf.assessment.signing-key-pem:}") String signingKeyPem,
            @Value("${uacrf.assessment.signing-key-path:}") String signingKeyPath,
            @Value("${uacrf.assessment.fips-mode:false}") boolean fipsMode,
            @Value("${uacrf.assessment.require-persistent-key:false}") boolean requirePersistentKey,
            ObjectProvider<GraphTopologyQuery> graphTopologyQueryProvider,
            ObjectProvider<MeteringRecorder> meteringRecorderProvider) {
        this(repository, certifier, signingKeyPem, signingKeyPath, fipsMode, requirePersistentKey,
                graphTopologyQueryProvider != null ? graphTopologyQueryProvider.getIfAvailable() : null,
                meteringRecorderProvider != null ? meteringRecorderProvider.getIfAvailable() : null);
    }

    public AssessmentEngineService(
            AssessmentRepository repository,
            PathIndependenceCertifier certifier,
            String signingKeyPem,
            String signingKeyPath,
            boolean fipsMode,
            boolean requirePersistentKey,
            GraphTopologyQuery graphTopologyQuery,
            MeteringRecorder meteringRecorder) {
        this.repository = repository;
        this.certifier = certifier;
        this.graphTopologyQuery = graphTopologyQuery;
        this.meteringRecorder = meteringRecorder;
        this.rsaKey = EnvelopeSigner.loadOrGeneratePersistentRsaKey(
                "uacrf-s07-key-1", signingKeyPem, signingKeyPath, fipsMode, requirePersistentKey);
        this.signer = new EnvelopeSigner(rsaKey, Clock.systemUTC());
    }

    public List<AssessmentDto> listAssessments(UUID tenantId, UUID environmentId) {
        return repository.listAssessments(tenantId, environmentId);
    }

    public List<PathCertificationDto> listPathCertifications(UUID tenantId, UUID environmentId) {
        return repository.listAllPathCertifications(tenantId, environmentId);
    }

    public List<DecisionEnvelopeDto> listDecisionEnvelopes(UUID tenantId, UUID environmentId) {
        return repository.listDecisionEnvelopes(tenantId, environmentId);
    }

    @Transactional
    public AssessmentDto createAssessment(UUID tenantId, UUID environmentId, String journeyCanonicalId,
                                          String journeyName, String failureScenario, List<String> scopedServices,
                                          String recoveryCandidate, UUID assessorId, String assessorName,
                                          UUID serviceOwnerId, String serviceOwnerName, String graphRevision) {
        UUID resolvedOwnerId = serviceOwnerId != null ? serviceOwnerId : assessorId;
        String resolvedOwnerName = (serviceOwnerName != null && !serviceOwnerName.isBlank()) ? serviceOwnerName : assessorName;
        String resolvedCandidate = (recoveryCandidate != null && !recoveryCandidate.isBlank())
                ? recoveryCandidate
                : "alternate-secondary-region";
        String resolvedRev = (graphRevision != null && !graphRevision.isBlank()) ? graphRevision : "rev-1";
        UUID assessmentId = repository.insertAssessment(
                tenantId, environmentId, journeyCanonicalId, journeyName, failureScenario,
                scopedServices, resolvedCandidate, assessorId, assessorName,
                resolvedOwnerId, resolvedOwnerName, resolvedRev);
        AssessmentDto created = getAssessment(tenantId, environmentId, assessmentId);
        repository.insertOutbox(
                tenantId, environmentId, "assessment.resilience_assessment.created",
                "ResilienceAssessment", assessmentId.toString(),
                UUID.randomUUID(), CanonicalJson.toJson(Map.of(
                        "assessmentId", assessmentId.toString(),
                        "journeyCanonicalId", journeyCanonicalId,
                        "failureScenario", failureScenario
                ))
        );
        if (meteringRecorder != null) {
            meteringRecorder.record(tenantId, environmentId, "ASSESSMENT_UNIT", "MULTI_CLOUD", 1L, "ASSESSMENT");
        }
        return created;
    }

    public AssessmentDto getAssessment(UUID tenantId, UUID environmentId, UUID assessmentId) {
        return repository.findAssessment(tenantId, environmentId, assessmentId)
                .orElseThrow(() -> new AssessmentDomainException(
                        HttpStatus.NOT_FOUND, "ASSESSMENT_NOT_FOUND", "Assessment not found: " + assessmentId));
    }

    @Transactional
    public PathCertificationDto certifyRecoveryPaths(CertifyPathsRequest req) {
        Map<String, String> primary = new LinkedHashMap<>(req.primaryCorrelationDomains());
        Map<String, String> alternate = new LinkedHashMap<>(req.alternateCorrelationDomains());
        List<String> graphNotes = new ArrayList<>();

        if (graphTopologyQuery != null) {
            var inspection = graphTopologyQuery.inspectSharedControlPlanes(
                    req.tenantId(), req.environmentId(), req.serviceCanonicalId());
            for (var col : inspection.collisions()) {
                boolean callerProvidedPrimary = hasDomain(primary, col.domain());
                boolean callerProvidedAlt = hasDomain(alternate, col.domain());
                // If caller omitted the domain or did not supply a distinct alternate control plane, inject S06 graph SPOF
                if (!callerProvidedPrimary || !callerProvidedAlt) {
                    primary.putIfAbsent(col.domain(), col.canonicalId());
                    alternate.putIfAbsent(col.domain(), col.canonicalId());
                    graphNotes.add(col.domain() + " (" + col.displayName() + ")");
                }
            }
        }

        var outcome = certifier.certify(primary, alternate);
        Set<String> mergedShared = new LinkedHashSet<>(outcome.sharedDomains());
        String finalSummary = outcome.witnessSummary();
        if (!graphNotes.isEmpty()) {
            finalSummary = finalSummary + " [S06 Neo4j SPOF verified: " + String.join(", ", graphNotes) + "]";
        }
        var cert = repository.insertCertification(
                req.tenantId(), req.environmentId(), req.assessmentId(),
                req.serviceCanonicalId(), req.primaryPathId(), req.alternatePathId(),
                outcome.status(), new ArrayList<>(mergedShared), finalSummary, req.graphRevision()
        );
        repository.insertOutbox(
                req.tenantId(), req.environmentId(), "assessment.path_certification.completed",
                "PathCertification", cert.certificationId().toString(),
                UUID.randomUUID(), CanonicalJson.toJson(cert)
        );
        return cert;
    }

    private static boolean hasDomain(Map<String, String> map, String domainKey) {
        return map.keySet().stream().anyMatch(k -> k != null && k.equalsIgnoreCase(domainKey));
    }

    @Transactional
    public AssessmentDto recordReview(UUID assessmentId, UUID actorId, ReviewDecisionRequest req) {
        AssessmentDto assessment = getAssessment(req.tenantId(), req.environmentId(), assessmentId);

        if ("INDEPENDENT".equalsIgnoreCase(req.reviewType())) {
            if (actorId.equals(assessment.assessorId()) || actorId.equals(assessment.serviceOwnerId())) {
                throw new AssessmentDomainException(
                        HttpStatus.FORBIDDEN,
                        "SELF_REVIEW_FORBIDDEN",
                        "Independent review requires a distinct principal from both assessor and service owner."
                );
            }
            repository.updateIndependentReview(assessmentId, actorId, req.reviewerName(), req.outcome());
        } else {
            repository.updateTechnicalReview(assessmentId, req.reviewerName(), req.outcome());
        }

        AssessmentDto refreshed = getAssessment(req.tenantId(), req.environmentId(), assessmentId);
        if ("APPROVED".equalsIgnoreCase(refreshed.technicalReviewStatus())
                && "APPROVED".equalsIgnoreCase(refreshed.independentReviewStatus())) {
            repository.issueReport(assessmentId, "CONDITIONALLY_READY",
                    "Report reviewed & issued with disclosed recovery test limitation.", "ISSUED");
        }
        return getAssessment(req.tenantId(), req.environmentId(), assessmentId);
    }

    @Transactional
    public DecisionEnvelopeDto sealDecisionEnvelope(UUID tenantId, UUID environmentId, UUID assessmentId, String actorName) {
        AssessmentDto assessment = getAssessment(tenantId, environmentId, assessmentId);
        Map<String, Object> manifest = Map.of(
                "assessmentId", assessment.assessmentId().toString(),
                "journeyCanonicalId", assessment.journeyCanonicalId(),
                "graphRevision", assessment.graphRevision(),
                "conclusionStatus", assessment.conclusionStatus(),
                "reportStatus", assessment.reportStatus(),
                "findingsCount", assessment.findings().size(),
                "pathCertificationsCount", assessment.pathCertifications().size()
        );
        String payloadJson = CanonicalJson.toJson(manifest);
        String sha256 = CanonicalJson.sha256Hex(CanonicalJson.canonicalizeBytes(manifest));
        String token = signer.sign(
                "uacrf-s07-assessment",
                ENVELOPE_AUDIENCE,
                assessmentId.toString(),
                UUID.randomUUID().toString(),
                Instant.now().plus(30, ChronoUnit.DAYS),
                Map.of("payloadSha256", sha256, "graphRevision", assessment.graphRevision())
        );

        DecisionEnvelopeDto sealed = repository.insertEnvelope(
                assessmentId, tenantId, environmentId, assessment.graphRevision(),
                sha256, token, payloadJson, actorName
        );
        repository.insertOutbox(
                tenantId, environmentId, "assessment.decision_envelope.sealed",
                "DecisionEnvelope", sealed.envelopeId().toString(),
                UUID.randomUUID(), payloadJson
        );
        return sealed;
    }

    public ReplayVerificationResult verifyReplay(VerifyReplayRequest req) {
        var row = repository.findEnvelope(req.tenantId(), req.environmentId(), req.envelopeId())
                .orElseThrow(() -> new AssessmentDomainException(
                        HttpStatus.NOT_FOUND, "ENVELOPE_NOT_FOUND", "Decision envelope not found: " + req.envelopeId()));

        boolean sigOk = false;
        String signedDigest = null;
        try {
            var claims = signer.verify(row.jwsToken(), rsaKey.toPublicJWK(), ENVELOPE_AUDIENCE);
            signedDigest = claims.getStringClaim("payloadSha256");
            sigOk = true;
        } catch (Exception ignored) {
            sigOk = false;
        }

        String candidateDigest = req.overridePayloadSha256() != null
                ? req.overridePayloadSha256()
                : row.payloadSha256();
        boolean digestOk = sigOk && row.payloadSha256().equals(signedDigest) && row.payloadSha256().equals(candidateDigest);

        return new ReplayVerificationResult(
                row.envelopeId(),
                sigOk,
                digestOk,
                (sigOk && digestOk) ? "VERIFIED" : "TAMPER_DETECTED",
                (sigOk && digestOk)
                        ? "RS256 signature and canonical SHA-256 chain-of-custody verified."
                        : "Cryptographic verification failed: SHA-256 mismatch or signature invalid.",
                Instant.now()
        );
    }
}
