package io.uacrf.core.policy.service;

import com.nimbusds.jose.jwk.RSAKey;
import io.uacrf.contracts.CanonicalEnums.GraphDeltaClassification;
import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.crypto.EnvelopeSigner;
import io.uacrf.core.policy.api.PolicyDomainException;
import io.uacrf.core.policy.api.PolicyDtos.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class PolicyAuthorityService {

    private final PolicyRepository repository;
    private final PolicyEvaluator policyEvaluator;
    private final MaterialGraphDeltaClassifier deltaClassifier;
    private final RSAKey rsaKey;
    private final EnvelopeSigner signer;
    private final String chatopsSigningSecret;

    public PolicyAuthorityService(PolicyRepository repository,
                                  PolicyEvaluator policyEvaluator,
                                  MaterialGraphDeltaClassifier deltaClassifier) {
        this(repository, policyEvaluator, deltaClassifier, "", "", false, false, "");
    }

    public PolicyAuthorityService(
            PolicyRepository repository,
            PolicyEvaluator policyEvaluator,
            MaterialGraphDeltaClassifier deltaClassifier,
            String signingKeyPem,
            String signingKeyPath,
            boolean fipsMode,
            boolean requirePersistentKey) {
        this(repository, policyEvaluator, deltaClassifier, signingKeyPem, signingKeyPath, fipsMode, requirePersistentKey, "");
    }

    @Autowired
    public PolicyAuthorityService(
            PolicyRepository repository,
            PolicyEvaluator policyEvaluator,
            MaterialGraphDeltaClassifier deltaClassifier,
            @Value("${uacrf.policy.signing-key-pem:}") String signingKeyPem,
            @Value("${uacrf.policy.signing-key-path:}") String signingKeyPath,
            @Value("${uacrf.policy.fips-mode:false}") boolean fipsMode,
            @Value("${uacrf.policy.require-persistent-key:false}") boolean requirePersistentKey,
            @Value("${uacrf.policy.chatops-signing-secret:${UACRF_CHATOPS_SIGNING_SECRET:}}") String chatopsSigningSecret) {
        this.repository = repository;
        this.policyEvaluator = policyEvaluator;
        this.deltaClassifier = deltaClassifier;
        this.rsaKey = EnvelopeSigner.loadOrGeneratePersistentRsaKey(
                "uacrf-s10-auth-key-1", signingKeyPem, signingKeyPath, fipsMode, requirePersistentKey);
        this.signer = new EnvelopeSigner(rsaKey, Clock.systemUTC());
        this.chatopsSigningSecret = chatopsSigningSecret != null ? chatopsSigningSecret.trim() : "";
    }

    public List<ProposalDto> listProposals(UUID tenantId, UUID environmentId) {
        return repository.listProposals(tenantId, environmentId);
    }

    public PolicyEvaluator.OpaStatus getOpaStatus() {
        return policyEvaluator.status();
    }

    public List<IssuedAuthorizationDto> listAuthorizations(UUID tenantId, UUID environmentId) {
        return repository.listAuthorizations(tenantId, environmentId);
    }

    @Transactional
    public ProposalDto createProposal(UUID actorId, CreateProposalRequest req) {
        var verdict = policyEvaluator.evaluate(new PolicyEvaluator.PolicyEvaluationRequest(
                req.tenantId(),
                req.environmentKind(),
                req.evidenceQualification(),
                req.resolvedGraphReconciliationStatus(),
                req.reversible(),
                req.blastRadiusCount(),
                req.resolvedRunbookCertified(),
                req.sectorMaxBlastRadius(),
                req.resolvedRequireDistinctApproval()
        ));
        if ("DENY".equals(verdict.outcome())) {
            throw new PolicyDomainException(HttpStatus.UNPROCESSABLE_ENTITY, "POLICY_DENIED",
                    "OPA policy denied recovery action (" + verdict.evaluationEngine() + "): " + verdict.reasons());
        }

        ProposalDto dto = new ProposalDto(
                UUID.randomUUID(), req.tenantId(), req.environmentId(), req.serviceCanonicalId(),
                req.actionType(), req.summaryTitle(), req.targetVersion(), req.reversible(),
                req.blastRadiusCount(), actorId, req.proposerName(), null, null,
                "PREAUTHORIZED".equals(verdict.outcome()) ? "APPROVED" : "PENDING_APPROVAL",
                verdict.outcome(), verdict.reasons(), req.graphRevision(), req.subgraphDigest(),
                req.evidenceQualification(), req.rationale(), Instant.now(),
                verdict.evaluationEngine(), verdict.policyVersion(), verdict.inputDigest()
        );
        repository.insertProposal(dto);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "policy.proposal.created",
                "RecoveryProposal", dto.proposalId().toString(), UUID.randomUUID(), CanonicalJson.toJson(dto));
        return dto;
    }

    @Transactional
    public ProposalDto approveProposal(UUID proposalId, UUID actorId, ApproveProposalRequest req) {
        ProposalDto proposal = repository.findProposal(req.tenantId(), req.environmentId(), proposalId)
                .orElseThrow(() -> new PolicyDomainException(
                        HttpStatus.NOT_FOUND, "PROPOSAL_NOT_FOUND", "Recovery proposal not found: " + proposalId));

        if (actorId.equals(proposal.proposerId())) {
            throw new PolicyDomainException(
                    HttpStatus.FORBIDDEN,
                    "SELF_APPROVAL_FORBIDDEN",
                    "Separation of duties: a recovery proposer cannot approve their own proposal."
            );
        }

        String nextStatus = "APPROVE".equalsIgnoreCase(req.decision()) ? "APPROVED" : "REJECTED";
        repository.updateApproval(proposalId, actorId, req.approverName(), nextStatus);
        ProposalDto refreshed = repository.findProposal(req.tenantId(), req.environmentId(), proposalId).orElseThrow();
        repository.insertOutbox(req.tenantId(), req.environmentId(), "policy.proposal.decided",
                "RecoveryProposal", proposalId.toString(), UUID.randomUUID(), CanonicalJson.toJson(refreshed));
        return refreshed;
    }

    @Transactional
    public IssuedAuthorizationDto issueBoundedAuthorization(UUID proposalId, IssueAuthorizationRequest req) {
        ProposalDto proposal = repository.findProposal(req.tenantId(), req.environmentId(), proposalId)
                .orElseThrow(() -> new PolicyDomainException(
                        HttpStatus.NOT_FOUND, "PROPOSAL_NOT_FOUND", "Recovery proposal not found: " + proposalId));

        if (!"APPROVED".equalsIgnoreCase(proposal.approvalStatus())) {
            throw new PolicyDomainException(
                    HttpStatus.CONFLICT, "APPROVAL_REQUIRED",
                    "Proposal must be APPROVED by an independent principal before authorization can be issued.");
        }

        GraphDeltaClassification delta = deltaClassifier.classify(
                proposal.graphRevision(), req.currentGraphRevision(),
                proposal.subgraphDigest(), req.currentSubgraphDigest(),
                proposal.blastRadiusCount(), req.currentBlastRadiusCount(),
                req.fallbackChanged()
        );

        if (!deltaClassifier.permitsAuthorization(delta)) {
            throw new PolicyDomainException(
                    HttpStatus.CONFLICT,
                    "MATERIAL_GRAPH_DELTA_INVALIDATED",
                    "Pre-execution P2 graph check detected " + delta + "; proposal must be re-evaluated before execution."
            );
        }

        UUID authId = UUID.randomUUID();
        String nonce = UUID.randomUUID().toString();
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(5, ChronoUnit.MINUTES);

        String targetSlug = slugSegment(proposal.serviceCanonicalId(), "service");
        String actionSlug = slugSegment(proposal.actionType(), "action");
        int maxTrafficPct = (req.maximumTrafficPercentage() != null && req.maximumTrafficPercentage() >= 1 && req.maximumTrafficPercentage() <= 100)
                ? req.maximumTrafficPercentage()
                : Math.min(100, Math.max(25, 100 / Math.max(1, proposal.blastRadiusCount())));
        String verificationPlan = (req.verificationPlanId() != null && !req.verificationPlanId().isBlank())
                ? req.verificationPlanId().trim()
                : "val-plan-" + targetSlug;
        String compensationPlan = (req.compensationPlanId() != null && !req.compensationPlanId().isBlank())
                ? req.compensationPlanId().trim()
                : "comp-" + actionSlug + "-" + targetSlug;

        BoundedRecoveryAuthorization envelope = new BoundedRecoveryAuthorization(
                "1.0",
                authId.toString(),
                proposalId.toString(),
                proposal.actionType(),
                List.of(proposal.serviceCanonicalId()),
                req.tenantId().toString(),
                req.environmentId().toString(),
                req.currentGraphRevision(),
                req.currentSubgraphDigest(),
                proposal.blastRadiusCount(),
                maxTrafficPct,
                List.of("DELETE_DATA", "MODIFY_IAM", "CROSS_TENANT_EXECUTION"),
                verificationPlan,
                compensationPlan,
                proposal.policyOutcome(),
                proposal.approverId() != null ? List.of(proposal.approverId().toString()) : List.of(),
                req.audience(),
                nonce,
                issuedAt,
                expiresAt
        );

        String jws = signer.sign(
                "uacrf-s10-authority",
                req.audience(),
                proposal.serviceCanonicalId(),
                nonce,
                expiresAt,
                Map.of(
                        "authorizationId", authId.toString(),
                        "graphRevision", req.currentGraphRevision(),
                        "target", proposal.serviceCanonicalId(),
                        "deltaClassification", delta.name()
                )
        );

        IssuedAuthorizationDto dto = new IssuedAuthorizationDto(
                authId, proposalId, nonce, req.audience(), delta.name(), false, jws, envelope, expiresAt
        );
        repository.insertAuthorization(dto);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "policy.authorization.issued",
                "BoundedAuthorization", authId.toString(), UUID.randomUUID(), CanonicalJson.toJson(dto));
        return dto;
    }

    @Transactional
    public void consumeNonce(String nonce) {
        int updated = repository.consumeNonce(nonce);
        if (updated == 0) {
            throw new PolicyDomainException(
                    HttpStatus.CONFLICT, "NONCE_REPLAY_OR_EXPIRED",
                    "Bounded authorization nonce is already consumed or expired.");
        }
    }

    public RSAKey getPublicJwk() {
        return rsaKey.toPublicJWK();
    }

    /**
     * Shift-Left CI/CD & GitOps Gate: checks PR/deployment dependency manifests for P5 shared-fate traps
     * and OPA fail-closed policy posture before release promotion.
     */
    public CiGateResult evaluateCiGate(CiGateRequest req) {
        List<String> sharedFateFindings = new ArrayList<>();
        List<String> combined = new ArrayList<>();
        if (req.declaredDependencies() != null) {
            combined.addAll(req.declaredDependencies());
        }
        if (req.sharedResources() != null) {
            combined.addAll(req.sharedResources());
        }

        for (String item : combined) {
            String upper = item != null ? item.toUpperCase(Locale.ROOT) : "";
            if (upper.contains("SHARED_KMS") || upper.contains("SINGLE_KMS")) {
                sharedFateFindings.add("P5_TRAP_KMS: Shared single-key KMS dependency (" + item + ")");
            }
            if (upper.contains("SINGLE_IDP") || upper.contains("SHARED_IDP")) {
                sharedFateFindings.add("P5_TRAP_IDP: Shared identity provider across failover regions (" + item + ")");
            }
            if (upper.contains("SINGLE_DNS") || upper.contains("SINGLE_ZONE") || upper.contains("SINGLE_AZ")) {
                sharedFateFindings.add("P5_TRAP_ZONE_DNS: Single failure domain routing/DNS (" + item + ")");
            }
            if (upper.contains("UNBOUNDED_AI")) {
                sharedFateFindings.add("AI_SAFETY_GATE: Unbounded autonomous AI mutation dependency (" + item + ")");
            }
        }

        var verdict = policyEvaluator.evaluate(new PolicyEvaluator.PolicyEvaluationRequest(
                req.tenantId(),
                req.environmentKind(),
                "QUALIFIED_EMPIRICAL",
                sharedFateFindings.isEmpty() ? "COMPLETE" : "DRIFTED",
                req.reversible(),
                Math.max(1, req.blastRadiusCount()),
                req.runbookCertified(),
                null,
                false
        ));

        List<String> reasons = new ArrayList<>(verdict.reasons());
        if (req.proposedSloTargetPct() != null && req.proposedSloTargetPct() < 99.0
                && ("PRODUCTION".equalsIgnoreCase(req.environmentKind()) || "REGULATED".equalsIgnoreCase(req.environmentKind()))) {
            reasons.add("PRODUCTION_SLO_BELOW_99: Proposed SLO " + req.proposedSloTargetPct() + "% is below 99.0% floor.");
        }
        if (req.multiRegionRequired() && !sharedFateFindings.isEmpty()) {
            reasons.add("MULTI_REGION_SPOF_VIOLATION: P5 cross-region independence failed in CI gate.");
        }

        String decision;
        int exitCode;
        if ("DENY".equals(verdict.outcome()) || (req.multiRegionRequired() && !sharedFateFindings.isEmpty()) || !req.reversible()) {
            decision = "BLOCK";
            exitCode = 1;
        } else if (!sharedFateFindings.isEmpty() || "APPROVAL_REQUIRED".equals(verdict.outcome())) {
            decision = "APPROVAL_REQUIRED";
            exitCode = 2;
        } else {
            decision = "ALLOW";
            exitCode = 0;
        }

        return new CiGateResult(
                req.serviceCanonicalId(),
                decision,
                exitCode,
                sharedFateFindings,
                reasons,
                verdict.evaluationEngine(),
                verdict.policyVersion(),
                Instant.now()
        );
    }

    /**
     * Interactive ChatOps (Slack / Teams) approval callback authenticated with HMAC-SHA256
     * signature while still enforcing two-person SELF_APPROVAL_FORBIDDEN in S10.
     */
    @Transactional
    public ProposalDto approveProposalViaChatOps(String rawBody, String signatureHeader, ChatOpsApproveRequest req) {
        if (chatopsSigningSecret.isBlank()) {
            throw new PolicyDomainException(HttpStatus.UNAUTHORIZED, "CHATOPS_SECRET_NOT_CONFIGURED",
                    "ChatOps webhook callback requires UACRF_CHATOPS_SIGNING_SECRET to be configured.");
        }
        if (signatureHeader == null || signatureHeader.isBlank()) {
            throw new PolicyDomainException(HttpStatus.UNAUTHORIZED, "INVALID_CHATOPS_SIGNATURE",
                    "Missing X-UACRF-ChatOps-Signature header.");
        }
        String expected = computeChatOpsHmacHex(chatopsSigningSecret, rawBody);
        String candidate = signatureHeader.startsWith("sha256=") ? signatureHeader.substring(7).trim() : signatureHeader.trim();
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), candidate.getBytes(StandardCharsets.UTF_8))) {
            throw new PolicyDomainException(HttpStatus.UNAUTHORIZED, "INVALID_CHATOPS_SIGNATURE",
                    "ChatOps signature mismatch.");
        }
        return approveProposal(
                req.proposalId(),
                req.actorPrincipalId(),
                new ApproveProposalRequest(req.tenantId(), req.environmentId(), req.approverName(), req.decision())
        );
    }

    public static String computeChatOpsHmacHex(String secret, String rawBody) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(rawBody.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed computing ChatOps HMAC-SHA256", ex);
        }
    }

    private static String slugSegment(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim();
        int colonIdx = trimmed.lastIndexOf(':');
        String leaf = colonIdx >= 0 && colonIdx + 1 < trimmed.length()
                ? trimmed.substring(colonIdx + 1)
                : trimmed;
        String normalized = leaf.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        return normalized.isEmpty() ? fallback : normalized;
    }
}
