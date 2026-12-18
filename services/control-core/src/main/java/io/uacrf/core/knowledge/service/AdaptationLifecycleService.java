package io.uacrf.core.knowledge.service;

import io.uacrf.crypto.CanonicalJson;
import io.uacrf.core.knowledge.api.KnowledgeDomainException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Operationalizes the NJBEI 2026 Appendix A Learn->Adapt lifecycle completion rule:
 * closes incidents into reviewed, owner-assigned adaptation proposals (policy thresholds,
 * runbooks, or fault drills) with strict separation of duties before approval.
 */
@Service
public class AdaptationLifecycleService {

    private static final Set<String> VALID_ARTIFACTS = Set.of(
            "POLICY_THRESHOLD", "RUNBOOK", "FAULT_DRILL"
    );

    private final JdbcTemplate jdbc;
    private final KnowledgeRepository repository;

    public AdaptationLifecycleService(JdbcTemplate jdbc, KnowledgeRepository repository) {
        this.jdbc = jdbc;
        this.repository = repository;
    }

    private static final RowMapper<AdaptationProposalDto> PROPOSAL_MAPPER = (rs, n) -> new AdaptationProposalDto(
            rs.getObject("proposal_id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            rs.getObject("environment_id", UUID.class),
            rs.getObject("learning_id", UUID.class),
            rs.getString("artifact_type"),
            rs.getString("target_ref"),
            rs.getString("rationale"),
            rs.getString("proposed_payload_json"),
            rs.getObject("proposer_id", UUID.class),
            rs.getString("proposer_name"),
            rs.getObject("accountable_owner_id", UUID.class),
            rs.getString("status"),
            rs.getObject("reviewer_id", UUID.class),
            rs.getString("reviewer_name"),
            rs.getString("decision_notes"),
            rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("decided_at") != null ? rs.getTimestamp("decided_at").toInstant() : null
    );

    public List<AdaptationProposalDto> listProposals(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT proposal_id, tenant_id, environment_id, learning_id, artifact_type, target_ref,
                       rationale, proposed_payload_json::text, proposer_id, proposer_name,
                       accountable_owner_id, status, reviewer_id, reviewer_name, decision_notes,
                       created_at, decided_at
                FROM knowledge.adaptation_proposal
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY created_at DESC
                """, PROPOSAL_MAPPER, tenantId, environmentId);
    }

    @Transactional
    public AdaptationProposalDto proposeAdaptation(UUID proposerId, ProposeAdaptationRequest req) {
        String artifactType = req.artifactType().trim().toUpperCase(Locale.ROOT);
        if (!VALID_ARTIFACTS.contains(artifactType)) {
            throw new KnowledgeDomainException(HttpStatus.BAD_REQUEST, "INVALID_ARTIFACT_TYPE",
                    "artifactType must be POLICY_THRESHOLD, RUNBOOK, or FAULT_DRILL.");
        }

        UUID proposalId = UUID.randomUUID();
        Instant now = Instant.now();
        String payloadJson = req.proposedPayloadJson() != null && !req.proposedPayloadJson().isBlank()
                ? req.proposedPayloadJson()
                : CanonicalJson.toJson(Map.of("targetRef", req.targetRef(), "rationale", req.rationale()));

        jdbc.update("""
                INSERT INTO knowledge.adaptation_proposal (
                    proposal_id, tenant_id, environment_id, learning_id, artifact_type, target_ref,
                    rationale, proposed_payload_json, proposer_id, proposer_name,
                    accountable_owner_id, status, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, 'PROPOSED', ?)
                """,
                proposalId, req.tenantId(), req.environmentId(), req.learningId(),
                artifactType, req.targetRef(), req.rationale(), payloadJson,
                proposerId, req.proposerName(), req.accountableOwnerId(), Timestamp.from(now));

        AdaptationProposalDto dto = findProposal(req.tenantId(), req.environmentId(), proposalId);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "learning.adaptation.proposed",
                "AdaptationProposal", proposalId.toString(), UUID.randomUUID(), CanonicalJson.toJson(dto));
        return dto;
    }

    @Transactional
    public AdaptationProposalDto decideAdaptation(UUID proposalId, UUID reviewerId, DecideAdaptationRequest req) {
        AdaptationProposalDto proposal = findProposal(req.tenantId(), req.environmentId(), proposalId);
        if (!"PROPOSED".equals(proposal.status())) {
            throw new KnowledgeDomainException(HttpStatus.CONFLICT, "PROPOSAL_ALREADY_DECIDED",
                    "Adaptation proposal already settled with status=" + proposal.status());
        }
        if (reviewerId.equals(proposal.proposerId())) {
            throw new KnowledgeDomainException(HttpStatus.FORBIDDEN, "SELF_APPROVAL_FORBIDDEN",
                    "Adaptation proposer cannot approve their own proposal.");
        }

        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            throw new KnowledgeDomainException(HttpStatus.BAD_REQUEST, "INVALID_DECISION",
                    "decision must be APPROVE or REJECT.");
        }

        String nextStatus = "APPROVE".equals(decision) ? "APPROVED" : "REJECTED";
        jdbc.update("""
                UPDATE knowledge.adaptation_proposal
                SET status = ?, reviewer_id = ?, reviewer_name = ?, decision_notes = ?, decided_at = now()
                WHERE tenant_id = ? AND environment_id = ? AND proposal_id = ?
                """,
                nextStatus, reviewerId, req.reviewerName(), req.decisionNotes(),
                req.tenantId(), req.environmentId(), proposalId);

        AdaptationProposalDto updated = findProposal(req.tenantId(), req.environmentId(), proposalId);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "learning.adaptation.decided",
                "AdaptationProposal", proposalId.toString(), UUID.randomUUID(), CanonicalJson.toJson(updated));
        return updated;
    }

    private AdaptationProposalDto findProposal(UUID tenantId, UUID environmentId, UUID proposalId) {
        return jdbc.query("""
                SELECT proposal_id, tenant_id, environment_id, learning_id, artifact_type, target_ref,
                       rationale, proposed_payload_json::text, proposer_id, proposer_name,
                       accountable_owner_id, status, reviewer_id, reviewer_name, decision_notes,
                       created_at, decided_at
                FROM knowledge.adaptation_proposal
                WHERE tenant_id = ? AND environment_id = ? AND proposal_id = ?
                """, PROPOSAL_MAPPER, tenantId, environmentId, proposalId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new KnowledgeDomainException(
                        HttpStatus.NOT_FOUND, "PROPOSAL_NOT_FOUND", "Adaptation proposal not found: " + proposalId));
    }

    public record AdaptationProposalDto(
            UUID proposalId,
            UUID tenantId,
            UUID environmentId,
            UUID learningId,
            String artifactType,
            String targetRef,
            String rationale,
            String proposedPayloadJson,
            UUID proposerId,
            String proposerName,
            UUID accountableOwnerId,
            String status,
            UUID reviewerId,
            String reviewerName,
            String decisionNotes,
            Instant createdAt,
            Instant decidedAt
    ) {
    }

    public record ProposeAdaptationRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            UUID learningId,
            @NotBlank String artifactType,
            @NotBlank String targetRef,
            @NotBlank String rationale,
            String proposedPayloadJson,
            @NotBlank String proposerName,
            @NotNull UUID accountableOwnerId
    ) {
    }

    public record DecideAdaptationRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String reviewerName,
            @NotBlank String decision,
            @NotBlank String decisionNotes
    ) {
    }
}
