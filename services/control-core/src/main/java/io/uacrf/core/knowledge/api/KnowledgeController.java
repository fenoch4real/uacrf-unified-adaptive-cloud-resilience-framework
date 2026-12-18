package io.uacrf.core.knowledge.api;

import io.uacrf.core.knowledge.api.KnowledgeDtos.*;
import io.uacrf.core.knowledge.service.AdaptationLifecycleService;
import io.uacrf.core.knowledge.service.KnowledgeGovernanceService;
import io.uacrf.core.knowledge.service.MlPromotionService;
import io.uacrf.core.knowledge.service.MlTrainingOrchestrationService;
import io.uacrf.core.knowledge.service.QuantitativeShadowEngine;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class KnowledgeController {

    private final KnowledgeGovernanceService service;
    private final QuantitativeShadowEngine quantitative;
    private final MlPromotionService mlPromotionService;
    private final MlTrainingOrchestrationService mlTrainingService;
    private final AdaptationLifecycleService adaptationService;

    public KnowledgeController(KnowledgeGovernanceService service,
                               QuantitativeShadowEngine quantitative,
                               MlPromotionService mlPromotionService,
                               MlTrainingOrchestrationService mlTrainingService,
                               AdaptationLifecycleService adaptationService) {
        this.service = service;
        this.quantitative = quantitative;
        this.mlPromotionService = mlPromotionService;
        this.mlTrainingService = mlTrainingService;
        this.adaptationService = adaptationService;
    }

    @GetMapping("/knowledge/articles")
    public List<ArticleDto> listArticles(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listArticles(tenantId, environmentId);
    }

    @PostMapping("/knowledge/articles")
    @ResponseStatus(HttpStatus.CREATED)
    public ArticleDto submitArticle(@RequestHeader("X-UACRF-Actor-Id") UUID actorId,
                                    @Valid @RequestBody CreateArticleRequest request) {
        return service.submitArticle(actorId, request);
    }

    @PostMapping("/knowledge/articles/{articleId}/review")
    public ArticleDto reviewArticle(@PathVariable UUID articleId,
                                    @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
                                    @Valid @RequestBody ReviewArticleRequest request) {
        return service.reviewArticle(articleId, actorId, request);
    }

    @GetMapping("/learning/items")
    public List<LearningItemDto> listLearningItems(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listLearningItems(tenantId, environmentId);
    }

    @PostMapping("/learning/items/{learningId}/close")
    public List<LearningItemDto> closeLearningItem(@PathVariable UUID learningId,
                                                   @Valid @RequestBody CloseLearningRequest request) {
        return service.closeLearningItem(learningId, request);
    }

    @GetMapping("/experiments")
    public List<ExperimentDto> listExperiments(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listExperiments(tenantId, environmentId);
    }

    @PostMapping("/experiments")
    public ExperimentDto runExperiment(@Valid @RequestBody RunExperimentRequest request) {
        return service.runExperiment(request);
    }

    @GetMapping("/quantitative/benchmarks")
    public PaperBenchmarkReport runQuantitativeBenchmarks() {
        return quantitative.runSection105Benchmark();
    }

    @GetMapping(value = "/quantitative/benchmarks.csv", produces = "text/csv")
    public String exportQuantitativeBenchmarksCsv() {
        return quantitative.toCsv(quantitative.runSection105Benchmark());
    }

    @GetMapping("/models")
    public List<MlPromotionService.ModelCardDto> listModels(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return mlPromotionService.listModelCards(tenantId, environmentId);
    }

    @PostMapping("/models")
    @ResponseStatus(HttpStatus.CREATED)
    public MlPromotionService.ModelCardDto registerModel(
            @RequestHeader("X-UACRF-Actor-Id") UUID ownerId,
            @Valid @RequestBody MlPromotionService.RegisterModelCardRequest req) {
        return mlPromotionService.registerModelCard(ownerId, req);
    }

    @PostMapping("/models/{modelCardId}/promote")
    public MlPromotionService.ModelCardDto promoteModel(
            @PathVariable UUID modelCardId,
            @RequestHeader("X-UACRF-Actor-Id") UUID approverId,
            @RequestParam String targetStage) {
        return mlPromotionService.promoteModel(modelCardId, approverId, targetStage);
    }

    @PostMapping("/models/{modelCardId}/drift-check")
    public MlPromotionService.ModelCardDto checkModelDrift(
            @PathVariable UUID modelCardId,
            @RequestParam BigDecimal observedDrift) {
        return mlPromotionService.evaluateDriftAndAutoDemote(modelCardId, observedDrift);
    }

    @GetMapping("/models/training-policy")
    public MlTrainingOrchestrationService.TrainingPolicyDto getTrainingPolicy(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return mlTrainingService.getTrainingPolicy(tenantId, environmentId);
    }

    @PostMapping("/models/training-policy")
    public MlTrainingOrchestrationService.TrainingPolicyDto updateTrainingPolicy(
            @RequestHeader(value = "X-UACRF-Actor-Name", required = false) String actorName,
            @Valid @RequestBody MlTrainingOrchestrationService.UpdateTrainingPolicyRequest request) {
        return mlTrainingService.updateTrainingPolicy(request, actorName);
    }

    @GetMapping("/models/training-jobs")
    public List<MlTrainingOrchestrationService.TrainingJobDto> listTrainingJobs(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return mlTrainingService.listTrainingJobs(tenantId, environmentId);
    }

    @PostMapping("/models/training-jobs")
    @ResponseStatus(HttpStatus.CREATED)
    public MlTrainingOrchestrationService.TrainingJobDto triggerTrainingJob(
            @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
            @Valid @RequestBody MlTrainingOrchestrationService.TriggerTrainingRequest request) {
        return mlTrainingService.triggerTrainingJob(actorId, request);
    }

    @PostMapping("/models/training-jobs/{jobId}/complete")
    public MlTrainingOrchestrationService.TrainingJobDto completeTrainingJob(
            @PathVariable UUID jobId,
            @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
            @Valid @RequestBody MlTrainingOrchestrationService.CompleteTrainingJobRequest request) {
        return mlTrainingService.completeTrainingJob(jobId, actorId, request);
    }

    @PostMapping("/models/shadow-predict")
    public Map<String, Object> predictShadowViaRayServe(
            @Valid @RequestBody MlTrainingOrchestrationService.ShadowPredictRequest request) {
        return mlTrainingService.predictShadowViaRayServe(request);
    }

    @GetMapping("/adaptations")
    public List<AdaptationLifecycleService.AdaptationProposalDto> listAdaptations(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return adaptationService.listProposals(tenantId, environmentId);
    }

    @PostMapping("/adaptations/propose")
    @ResponseStatus(HttpStatus.CREATED)
    public AdaptationLifecycleService.AdaptationProposalDto proposeAdaptation(
            @RequestHeader("X-UACRF-Actor-Id") UUID proposerId,
            @Valid @RequestBody AdaptationLifecycleService.ProposeAdaptationRequest request) {
        return adaptationService.proposeAdaptation(proposerId, request);
    }

    @PostMapping("/adaptations/{proposalId}/decision")
    public AdaptationLifecycleService.AdaptationProposalDto decideAdaptation(
            @PathVariable UUID proposalId,
            @RequestHeader("X-UACRF-Actor-Id") UUID reviewerId,
            @Valid @RequestBody AdaptationLifecycleService.DecideAdaptationRequest request) {
        return adaptationService.decideAdaptation(proposalId, reviewerId, request);
    }
}
