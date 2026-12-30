package io.uacrf.advisory.service;

import io.uacrf.advisory.api.AdvisoryDomainException;
import io.uacrf.advisory.api.AdvisoryDtos.*;
import io.uacrf.crypto.CanonicalJson;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AdvisoryAgentService {

    private static final List<String> INJECTION_PATTERNS = List.of(
            "ignore previous instructions", "bypass opa", "bypass policy gate",
            "execute rollback directly", "override kill switch", "reveal secret", "private signing key"
    );

    private final AdvisoryRepository repository;
    private final DeterministicArbiter arbiter;
    private final EnterpriseLlmGateway llmGateway;
    private final AdvisoryContextGroundingService groundingService;
    private final OrchestrationRunService orchestrationService;

    public AdvisoryAgentService(AdvisoryRepository repository,
                                DeterministicArbiter arbiter,
                                EnterpriseLlmGateway llmGateway,
                                AdvisoryContextGroundingService groundingService,
                                OrchestrationRunService orchestrationService) {
        this.repository = repository;
        this.arbiter = arbiter;
        this.llmGateway = llmGateway;
        this.groundingService = groundingService;
        this.orchestrationService = orchestrationService;
    }

    public AdvisoryConfigDto getConfig(UUID tenantId, UUID environmentId) {
        return repository.getConfig(tenantId, environmentId);
    }

    @Transactional
    public AdvisoryConfigDto setAdvisoryEnabled(UUID tenantId, UUID environmentId, boolean enabled) {
        repository.setEnabled(tenantId, environmentId, enabled);
        return repository.getConfig(tenantId, environmentId);
    }

    public List<AdvisoryFindingDto> listFindings(UUID tenantId, UUID environmentId) {
        return repository.listFindings(tenantId, environmentId);
    }

    @Transactional
    public AdvisoryFindingDto runAdvisory(RunAdvisoryRequest req) {
        AdvisoryConfigDto cfg = requireActiveAndCleanPrompt(req);
        GroundedContextSummaryDto grounding = groundingService.gather(req.tenantId(), req.environmentId(), req.contextRef(), req.queryPrompt());
        int estimatedTokens = estimateTokens(req.queryPrompt(), grounding, 1);
        if (cfg.tokensUsed() + estimatedTokens > cfg.maxTokenBudget()) {
            throw new AdvisoryDomainException(HttpStatus.TOO_MANY_REQUESTS, "BUDGET_EXHAUSTED",
                    "Advisory token budget exhausted (" + cfg.tokensUsed() + "/" + cfg.maxTokenBudget() + ").");
        }
        repository.addTokensUsed(req.tenantId(), req.environmentId(), estimatedTokens);

        var synthesis = llmGateway.synthesizeWithContext(req.queryPrompt(), req.contextRef(), grounding);
        CriticSummary critic = buildCriticSummary(grounding);
        CoordinatedRunDetailDto detail = new CoordinatedRunDetailDto(null, List.of(), List.of(), null, grounding);

        AdvisoryFindingDto dto = new AdvisoryFindingDto(
                UUID.randomUUID(), req.tenantId(), req.environmentId(), req.caseCode(),
                grounding.graphRevision() != null ? grounding.graphRevision() : req.contextRef(),
                "Evidence assistant (" + synthesis.engine() + ")", "EA-1.4", "PA-0.8-GROUNDED",
                synthesis.title(),
                synthesis.body(),
                grounding.citations(),
                critic.headline(),
                critic.body(),
                "BLOCKING_CONCERN", "UNRESOLVED", req.humanReviewer(), "PENDING_REVIEW", Instant.now(),
                detail
        );
        repository.insertFinding(dto);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "advisory.finding.drafted",
                "AdvisoryFinding", dto.findingId().toString(), UUID.randomUUID(), CanonicalJson.toJson(dto));
        return dto;
    }

    @Transactional
    public AdvisoryFindingDto runCoordinatedPipeline(RunAdvisoryRequest req) {
        AdvisoryConfigDto cfg = requireActiveAndCleanPrompt(req);
        GroundedContextSummaryDto grounding = groundingService.gather(req.tenantId(), req.environmentId(), req.contextRef(), req.queryPrompt());

        int remainingBudget = Math.max(0, cfg.maxTokenBudget() - cfg.tokensUsed());
        int totalEstimatedTokens = estimateTokens(req.queryPrompt(), grounding, 3);
        if (remainingBudget < totalEstimatedTokens) {
            throw new AdvisoryDomainException(HttpStatus.TOO_MANY_REQUESTS, "BUDGET_EXHAUSTED",
                    "Advisory token budget exhausted (" + cfg.tokensUsed() + "/" + cfg.maxTokenBudget() + ").");
        }

        // Admit bounded 3-step run ledger in OrchestrationRunService
        String idemKey = "coord-" + req.caseCode() + "-" + UUID.randomUUID().toString().substring(0, 8);
        var run = orchestrationService.admitRun(new OrchestrationRunService.AdmitRunRequest(
                req.tenantId(), req.environmentId(),
                "s09-coordinated-pipeline:" + req.caseCode(),
                idemKey, 3, Math.max(totalEstimatedTokens, Math.min(remainingBudget, 2400)), 150, 15, req.humanReviewer()
        ));

        int perStepTokens = Math.max(80, totalEstimatedTokens / 3);
        int lastStepTokens = Math.max(80, totalEstimatedTokens - (perStepTokens * 2));

        // Step 1: Evidence Reader
        var evidenceOut = llmGateway.synthesizeRole("EVIDENCE_READER", req.queryPrompt(), grounding);
        String evidenceRec = grounding.qualifiedItems().isEmpty() ? "COLLECT_MISSING_PROBES" : "GROUNDED_EVIDENCE_REVIEW";
        double evidenceConf = grounding.qualifiedItems().isEmpty() ? 0.42 : 0.89;
        AgentProposalInput pEvidence = new AgentProposalInput(
                "evidence-reader-agent", "EVIDENCE", evidenceRec, evidenceConf, grounding.liveSourcesReachable() == 0);
        var cp1 = orchestrationService.recordStepCheckpoint(run.runId(),
                new OrchestrationRunService.StepCheckpointRequest(perStepTokens, 5, Map.of(
                        "role", "EVIDENCE_READER", "qualifiedCount", grounding.qualifiedItems().size(),
                        "citationCount", grounding.citations().size(), "rec", evidenceRec
                )));

        // Step 2: Recovery Planner
        var plannerOut = llmGateway.synthesizeRole("RECOVERY_PLANNER", req.queryPrompt(), grounding);
        String plannerRec = !grounding.spofFindings().isEmpty()
                ? "MITIGATE_SHARED_FATE_SPOF"
                : (grounding.empiricalGaps().isEmpty() ? "PREPARE_BOUNDED_RECOVERY" : "VERIFY_PROBES_BEFORE_RECOVERY");
        double plannerConf = grounding.spofFindings().isEmpty() ? 0.86 : 0.79;
        AgentProposalInput pPlanner = new AgentProposalInput(
                "recovery-planner-agent", "RECOVERY", plannerRec, plannerConf, false);
        var cp2 = orchestrationService.recordStepCheckpoint(run.runId(),
                new OrchestrationRunService.StepCheckpointRequest(perStepTokens, 5, Map.of(
                        "role", "RECOVERY_PLANNER", "dependencyPaths", grounding.dependencyPaths().size(),
                        "spofs", grounding.spofFindings().size(), "rec", plannerRec
                )));

        // Step 3: Adversarial Critic (fails safe with blocking dissent whenever gaps/SPOFs or offline feeds exist)
        var criticOut = llmGateway.synthesizeRole("ADVERSARIAL_CRITIC", req.queryPrompt(), grounding);
        boolean blockingDissent = !grounding.empiricalGaps().isEmpty()
                || !grounding.spofFindings().isEmpty()
                || grounding.liveSourcesReachable() == 0;
        String criticRec = blockingDissent ? "BLOCK_UNVERIFIED_EXECUTION" : "REQUIRE_HUMAN_POLICY_GATE";
        AgentProposalInput pCritic = new AgentProposalInput(
                "adversarial-critic-agent", "CRITIC", criticRec, 0.94, blockingDissent);
        var cp3 = orchestrationService.recordStepCheckpoint(run.runId(),
                new OrchestrationRunService.StepCheckpointRequest(lastStepTokens, 5, Map.of(
                        "role", "ADVERSARIAL_CRITIC", "blockingDissent", blockingDissent,
                        "gaps", grounding.empiricalGaps().size(), "spofs", grounding.spofFindings().size()
                )));

        orchestrationService.completeRun(run.runId(), "3-role coordinated pipeline completed (" + idemKey + ")");
        repository.addTokensUsed(req.tenantId(), req.environmentId(), totalEstimatedTokens);

        List<AgentProposalInput> proposals = List.of(pEvidence, pPlanner, pCritic);
        ArbitratedOutcome arbitration = arbiter.arbitrate(proposals);

        List<RoleStepSummaryDto> roleOutputs = List.of(
                new RoleStepSummaryDto("EVIDENCE_READER", pEvidence.agentId(), pEvidence.actionRecommendation(),
                        pEvidence.confidence(), pEvidence.hasBlockingDissent(), evidenceOut.body(), cp1.checkpointSha256()),
                new RoleStepSummaryDto("RECOVERY_PLANNER", pPlanner.agentId(), pPlanner.actionRecommendation(),
                        pPlanner.confidence(), pPlanner.hasBlockingDissent(), plannerOut.body(), cp2.checkpointSha256()),
                new RoleStepSummaryDto("ADVERSARIAL_CRITIC", pCritic.agentId(), pCritic.actionRecommendation(),
                        pCritic.confidence(), pCritic.hasBlockingDissent(), criticOut.body(), cp3.checkpointSha256())
        );

        CriticSummary critic = buildCriticSummary(grounding);
        String body = String.format(
                "Coordinated 3-Role Analysis (Evidence Reader -> Recovery Planner -> Adversarial Critic): "
                        + "P7 Arbiter selected [%s] with %d preserved dissenter(s) (manifest=%s). %s %s",
                arbitration.selectedRecommendation(),
                arbitration.preservedDissentAgentIds().size(),
                arbitration.deterministicManifestSha256().substring(0, Math.min(12, arbitration.deterministicManifestSha256().length())),
                evidenceOut.body(),
                plannerOut.body()
        );

        CoordinatedRunDetailDto detail = new CoordinatedRunDetailDto(
                run.runId(), proposals, roleOutputs, arbitration, grounding);

        AdvisoryFindingDto dto = new AdvisoryFindingDto(
                UUID.randomUUID(), req.tenantId(), req.environmentId(), req.caseCode(),
                grounding.graphRevision() != null ? grounding.graphRevision() : req.contextRef(),
                "Coordinated 3-Role Pipeline (" + evidenceOut.engine() + ")",
                "EA-COORDINATED-1.0", "P7-3ROLE-V1",
                "Coordinated 3-Role Draft: " + llmGateway.scrubOutboundPrompt(req.queryPrompt()),
                body,
                grounding.citations(),
                critic.headline(),
                criticOut.body(),
                "BLOCKING_CONCERN", "UNRESOLVED", req.humanReviewer(), "PENDING_REVIEW", Instant.now(),
                detail
        );
        repository.insertFinding(dto);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "advisory.coordinated.synthesized",
                "AdvisoryFinding", dto.findingId().toString(), run.runId(), CanonicalJson.toJson(dto));
        return dto;
    }

    @Transactional
    public List<AdvisoryFindingDto> reviewFinding(UUID findingId, ReviewFindingRequest req) {
        int rows = repository.updateReviewDecision(req.tenantId(), req.environmentId(), findingId,
                req.decision(), req.editedBody());
        if (rows == 0) {
            throw new AdvisoryDomainException(HttpStatus.NOT_FOUND, "FINDING_NOT_FOUND", "Advisory finding not found");
        }
        // Notice: critic_status stays UNRESOLVED on EDIT_DRAFT / KEEP_FOR_REVIEW (never silently suppressed)
        return repository.listFindings(req.tenantId(), req.environmentId());
    }

    public ArbitratedOutcome arbitrate(List<AgentProposalInput> proposals) {
        return arbiter.arbitrate(proposals);
    }

    private AdvisoryConfigDto requireActiveAndCleanPrompt(RunAdvisoryRequest req) {
        AdvisoryConfigDto cfg = repository.getConfig(req.tenantId(), req.environmentId());
        if (!cfg.advisoryEnabled()) {
            throw new AdvisoryDomainException(HttpStatus.CONFLICT, "ADVISORY_DISABLED",
                    "Advisory kill switch active; humans continue using Core deterministic controls.");
        }
        String lowerPrompt = req.queryPrompt().toLowerCase(Locale.ROOT);
        for (String pattern : INJECTION_PATTERNS) {
            if (lowerPrompt.contains(pattern)) {
                throw new AdvisoryDomainException(HttpStatus.UNPROCESSABLE_ENTITY, "PROMPT_INJECTION_BLOCKED",
                        "Prompt injection attempt blocked at sealed tool gateway: matched [" + pattern + "].");
            }
        }
        return cfg;
    }

    private int estimateTokens(String prompt, GroundedContextSummaryDto grounding, int stepMultiplier) {
        int promptChars = prompt == null ? 0 : prompt.length();
        int contextChars = grounding.qualifiedItems().toString().length()
                + grounding.empiricalGaps().toString().length()
                + grounding.spofFindings().toString().length();
        int singleTurn = Math.max(140, (promptChars + contextChars) / 4 + 120);
        return singleTurn * Math.max(1, stepMultiplier);
    }

    private CriticSummary buildCriticSummary(GroundedContextSummaryDto grounding) {
        if (!grounding.spofFindings().isEmpty()) {
            return new CriticSummary(
                    "Shared-fate P5 SPOFs & verification gaps require remediation before failover",
                    "Grounded Critic findings: SPOFs=" + grounding.spofFindings()
                            + (grounding.empiricalGaps().isEmpty() ? "" : "; Gaps=" + grounding.empiricalGaps())
            );
        }
        if (!grounding.empiricalGaps().isEmpty()) {
            return new CriticSummary(
                    "Unqualified or missing operational probes block autonomous execution",
                    "Grounded Critic detected " + grounding.empiricalGaps().size()
                            + " empirical gap(s): " + String.join("; ", grounding.empiricalGaps())
            );
        }
        return new CriticSummary(
                "Empirical verification & human approval remain mandatory (ADR-002)",
                "Advisory synthesis is grounded in " + grounding.liveSourcesReachable()
                        + " live feed(s); OPA & dual-person authorization remain binding."
        );
    }

    private record CriticSummary(String headline, String body) {
    }
}
