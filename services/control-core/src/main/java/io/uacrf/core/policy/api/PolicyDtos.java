package io.uacrf.core.policy.api;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PolicyDtos {

    private PolicyDtos() {
    }

    public record ProposalDto(
            UUID proposalId,
            UUID tenantId,
            UUID environmentId,
            String serviceCanonicalId,
            String actionType,
            String summaryTitle,
            String targetVersion,
            boolean reversible,
            int blastRadiusCount,
            UUID proposerId,
            String proposerName,
            UUID approverId,
            String approverName,
            String approvalStatus,
            String policyOutcome,
            List<String> policyReasons,
            String graphRevision,
            String subgraphDigest,
            String evidenceQualification,
            String rationale,
            Instant updatedAt,
            String evaluationEngine,
            String policyVersion,
            String decisionInputDigest
    ) {
    }

    public record CreateProposalRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String serviceCanonicalId,
            @NotBlank String actionType,
            @NotBlank String summaryTitle,
            @NotBlank String targetVersion,
            boolean reversible,
            int blastRadiusCount,
            @NotBlank String environmentKind,
            @NotBlank String proposerName,
            @NotBlank String graphRevision,
            @NotBlank String subgraphDigest,
            @NotBlank String evidenceQualification,
            @NotBlank String rationale,
            String graphReconciliationStatus,
            Boolean runbookCertified,
            Integer sectorMaxBlastRadius,
            Boolean requireDistinctApproval
    ) {
        public CreateProposalRequest(
                UUID tenantId,
                UUID environmentId,
                String serviceCanonicalId,
                String actionType,
                String summaryTitle,
                String targetVersion,
                boolean reversible,
                int blastRadiusCount,
                String environmentKind,
                String proposerName,
                String graphRevision,
                String subgraphDigest,
                String evidenceQualification,
                String rationale) {
            this(tenantId, environmentId, serviceCanonicalId, actionType, summaryTitle, targetVersion,
                    reversible, blastRadiusCount, environmentKind, proposerName, graphRevision,
                    subgraphDigest, evidenceQualification, rationale, "COMPLETE", Boolean.TRUE, null, Boolean.FALSE);
        }

        public String resolvedGraphReconciliationStatus() {
            return graphReconciliationStatus == null || graphReconciliationStatus.isBlank()
                    ? "COMPLETE" : graphReconciliationStatus;
        }

        public boolean resolvedRunbookCertified() {
            return runbookCertified == null || runbookCertified;
        }

        public boolean resolvedRequireDistinctApproval() {
            return Boolean.TRUE.equals(requireDistinctApproval);
        }
    }

    public record ApproveProposalRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String approverName,
            @NotBlank String decision // APPROVE | REJECT
    ) {
    }

    public record IssueAuthorizationRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String currentGraphRevision,
            @NotBlank String currentSubgraphDigest,
            int currentBlastRadiusCount,
            boolean fallbackChanged,
            @NotBlank String audience,
            Integer maximumTrafficPercentage,
            String verificationPlanId,
            String compensationPlanId
    ) {
        public IssueAuthorizationRequest(
                UUID tenantId,
                UUID environmentId,
                String currentGraphRevision,
                String currentSubgraphDigest,
                int currentBlastRadiusCount,
                boolean fallbackChanged,
                String audience) {
            this(tenantId, environmentId, currentGraphRevision, currentSubgraphDigest,
                    currentBlastRadiusCount, fallbackChanged, audience, null, null, null);
        }
    }

    public record IssuedAuthorizationDto(
            UUID authorizationId,
            UUID proposalId,
            String nonce,
            String audience,
            String deltaClassification,
            boolean consumed,
            String jwsToken,
            BoundedRecoveryAuthorization envelope,
            Instant expiresAt
    ) {
    }

    public record CiGateRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String serviceCanonicalId,
            @NotBlank String environmentKind,
            List<String> declaredDependencies,
            List<String> sharedResources,
            boolean multiRegionRequired,
            boolean reversible,
            int blastRadiusCount,
            boolean runbookCertified,
            Double proposedSloTargetPct
    ) {
    }

    public record CiGateResult(
            String serviceCanonicalId,
            String decision,
            int exitCode,
            List<String> sharedFateFindings,
            List<String> reasons,
            String evaluationEngine,
            String policyVersion,
            Instant evaluatedAt
    ) {
    }

    public record ChatOpsApproveRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotNull UUID proposalId,
            @NotNull UUID actorPrincipalId,
            @NotBlank String approverName,
            @NotBlank String decision,
            String channelId
    ) {
    }
}
