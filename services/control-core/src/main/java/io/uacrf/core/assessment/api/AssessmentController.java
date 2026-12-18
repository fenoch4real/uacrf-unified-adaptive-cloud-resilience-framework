package io.uacrf.core.assessment.api;

import io.uacrf.core.assessment.api.AssessmentDtos.*;
import io.uacrf.core.assessment.service.AssessmentEngineService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class AssessmentController {

    private final AssessmentEngineService service;

    public AssessmentController(AssessmentEngineService service) {
        this.service = service;
    }

    @GetMapping("/assessments")
    public List<AssessmentDto> listAssessments(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listAssessments(tenantId, environmentId);
    }

    @PostMapping("/assessments")
    public AssessmentDto createAssessment(
            @RequestHeader(value = "X-UACRF-Actor-Id", defaultValue = "33333333-3333-7333-8333-333333333303") UUID actorId,
            @RequestHeader(value = "X-UACRF-Actor-Name", defaultValue = "Platform Operator") String actorName,
            @Valid @RequestBody CreateAssessmentPayload request) {
        return service.createAssessment(
                request.tenantId(),
                request.environmentId(),
                request.journeyCanonicalId(),
                request.journeyName(),
                request.failureScenario(),
                request.scopedServices(),
                request.recoveryCandidate(),
                actorId,
                actorName,
                request.serviceOwnerId(),
                request.serviceOwnerName(),
                request.graphRevision()
        );
    }

    public record CreateAssessmentPayload(
            @jakarta.validation.constraints.NotNull UUID tenantId,
            @jakarta.validation.constraints.NotNull UUID environmentId,
            @jakarta.validation.constraints.NotBlank String journeyCanonicalId,
            @jakarta.validation.constraints.NotBlank String journeyName,
            @jakarta.validation.constraints.NotBlank String failureScenario,
            List<String> scopedServices,
            String recoveryCandidate,
            UUID serviceOwnerId,
            String serviceOwnerName,
            String graphRevision
    ) {}

    @GetMapping("/assessments/{assessmentId}")
    public AssessmentDto getAssessment(@PathVariable UUID assessmentId,
                                       @RequestParam UUID tenantId,
                                       @RequestParam UUID environmentId) {
        return service.getAssessment(tenantId, environmentId, assessmentId);
    }

    @PostMapping("/assessments/{assessmentId}/reviews")
    public AssessmentDto recordReview(@PathVariable UUID assessmentId,
                                      @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
                                      @Valid @RequestBody ReviewDecisionRequest request) {
        return service.recordReview(assessmentId, actorId, request);
    }

    @PostMapping("/assessments/{assessmentId}/envelopes")
    public DecisionEnvelopeDto sealEnvelope(@PathVariable UUID assessmentId,
                                            @RequestParam UUID tenantId,
                                            @RequestParam UUID environmentId,
                                            @RequestHeader(value = "X-UACRF-Actor-Name", defaultValue = "Platform Authority") String actorName) {
        return service.sealDecisionEnvelope(tenantId, environmentId, assessmentId, actorName);
    }

    @GetMapping("/path-certifications")
    public List<PathCertificationDto> listPathCertifications(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listPathCertifications(tenantId, environmentId);
    }

    @PostMapping("/path-certifications")
    public PathCertificationDto certifyPaths(@Valid @RequestBody CertifyPathsRequest request) {
        return service.certifyRecoveryPaths(request);
    }

    @GetMapping("/decision-replays")
    public List<DecisionEnvelopeDto> listDecisionReplays(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listDecisionEnvelopes(tenantId, environmentId);
    }

    @PostMapping("/decision-replays")
    public ReplayVerificationResult verifyReplay(@Valid @RequestBody VerifyReplayRequest request) {
        return service.verifyReplay(request);
    }
}
