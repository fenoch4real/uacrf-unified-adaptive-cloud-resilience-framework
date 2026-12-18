package io.uacrf.core.policy.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.core.policy.api.PolicyDtos.*;
import io.uacrf.core.policy.service.BreakGlassService;
import io.uacrf.core.policy.service.PolicyAuthorityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1/policy")
public class PolicyController {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final PolicyAuthorityService service;
    private final BreakGlassService breakGlassService;

    public PolicyController(PolicyAuthorityService service, BreakGlassService breakGlassService) {
        this.service = service;
        this.breakGlassService = breakGlassService;
    }

    @GetMapping("/status")
    public io.uacrf.core.policy.service.PolicyEvaluator.OpaStatus policyStatus() {
        return service.getOpaStatus();
    }

    @GetMapping("/proposals")
    public List<ProposalDto> listProposals(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listProposals(tenantId, environmentId);
    }

    @PostMapping("/proposals")
    @ResponseStatus(HttpStatus.CREATED)
    public ProposalDto createProposal(@RequestHeader("X-UACRF-Actor-Id") UUID actorId,
                                      @Valid @RequestBody CreateProposalRequest request) {
        return service.createProposal(actorId, request);
    }

    @PostMapping("/proposals/{proposalId}/approve")
    public ProposalDto approveProposal(@PathVariable UUID proposalId,
                                       @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
                                       @Valid @RequestBody ApproveProposalRequest request) {
        return service.approveProposal(proposalId, actorId, request);
    }

    @GetMapping("/authorizations")
    public List<IssuedAuthorizationDto> listAuthorizations(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listAuthorizations(tenantId, environmentId);
    }

    @PostMapping("/proposals/{proposalId}/authorizations")
    @ResponseStatus(HttpStatus.CREATED)
    public IssuedAuthorizationDto issueAuthorization(@PathVariable UUID proposalId,
                                                     @Valid @RequestBody IssueAuthorizationRequest request) {
        return service.issueBoundedAuthorization(proposalId, request);
    }

    @PostMapping("/authorizations/consume")
    public Map<String, Object> consumeNonce(@RequestParam String nonce) {
        service.consumeNonce(nonce);
        return Map.of("nonce", nonce, "consumed", true);
    }

    @GetMapping("/break-glass")
    public List<BreakGlassService.BreakGlassGrantDto> listBreakGlass(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return breakGlassService.listGrants(tenantId, environmentId);
    }

    @PostMapping("/break-glass")
    @ResponseStatus(HttpStatus.CREATED)
    public BreakGlassService.BreakGlassGrantDto issueBreakGlass(@Valid @RequestBody BreakGlassService.BreakGlassRequest request) {
        return breakGlassService.issueBreakGlass(request);
    }

    @PostMapping("/ci-gate")
    public CiGateResult evaluateCiGate(@Valid @RequestBody CiGateRequest request) {
        return service.evaluateCiGate(request);
    }

    @PostMapping("/chatops/approve")
    public ProposalDto chatopsApprove(
            @RequestBody String rawPayload,
            @RequestHeader(value = "X-UACRF-ChatOps-Signature", required = false) String signature) {
        ChatOpsApproveRequest parsed;
        try {
            parsed = MAPPER.readValue(rawPayload, ChatOpsApproveRequest.class);
        } catch (Exception ex) {
            throw new PolicyDomainException(HttpStatus.BAD_REQUEST, "INVALID_CHATOPS_JSON", "Malformed ChatOps approval JSON");
        }
        return service.approveProposalViaChatOps(rawPayload, signature, parsed);
    }
}
