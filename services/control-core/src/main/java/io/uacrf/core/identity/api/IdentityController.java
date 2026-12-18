package io.uacrf.core.identity.api;

import io.uacrf.core.identity.api.IdentityDtos.*;
import io.uacrf.core.identity.service.IdentityAuthorityService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
public class IdentityController {

    private final IdentityAuthorityService service;

    public IdentityController(IdentityAuthorityService service) {
        this.service = service;
    }

    @GetMapping("/.well-known/jwks.json")
    public Map<String, Object> jwks() {
        return service.jwks();
    }

    @GetMapping("/v1/tenants/{tenantId}/environments")
    public List<EnvironmentView> listEnvironments(@PathVariable UUID tenantId) {
        return service.listEnvironments(tenantId);
    }

    @GetMapping("/v1/tenants/{tenantId}/environments/{environmentId}")
    public EnvironmentView getEnvironment(@PathVariable UUID tenantId, @PathVariable UUID environmentId) {
        return service.getEnvironment(tenantId, environmentId);
    }

    @PostMapping("/v1/tenants/{tenantId}/environments")
    public ResponseEntity<EnvironmentView> createEnvironment(
            @PathVariable UUID tenantId,
            @RequestHeader(value = "X-UACRF-Actor-Id", defaultValue = "33333333-3333-7333-8333-333333333303") UUID actorId,
            @Valid @RequestBody CreateEnvironmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createEnvironment(tenantId, actorId, request));
    }

    @GetMapping("/v1/principals")
    public List<PrincipalView> listPrincipals(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listPrincipals(tenantId, environmentId);
    }

    @PostMapping("/v1/principals")
    public ResponseEntity<PrincipalView> admitPrincipal(
            @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody AdmitPrincipalRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.admitPrincipal(actorId, idempotencyKey, request));
    }

    @PostMapping("/v1/principals/{principalId}:disable")
    public PrincipalView disablePrincipal(
            @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
            @PathVariable UUID principalId,
            @Valid @RequestBody DisablePrincipalRequest request) {
        return service.disablePrincipal(actorId, principalId, request);
    }

    @GetMapping("/v1/owner-candidates")
    public List<PrincipalView> listOwnerCandidates(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listEligibleOwners(tenantId, environmentId);
    }

    @GetMapping("/v1/grants/decisions")
    public List<GrantDecisionView> listGrantDecisions(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listGrantDecisions(tenantId, environmentId);
    }

    @PostMapping("/v1/grants/decisions")
    public ResponseEntity<GrantDecisionView> createGrantDecision(
            @RequestHeader("X-UACRF-Actor-Id") UUID approverId,
            @Valid @RequestBody CreateGrantDecisionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createGrantDecision(approverId, request));
    }

    @GetMapping("/v1/memberships")
    public List<MembershipView> listMemberships(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listMemberships(tenantId, environmentId);
    }

    @PostMapping("/v1/memberships")
    public ResponseEntity<MembershipView> createMembership(
            @RequestHeader("X-UACRF-Actor-Id") UUID managerId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateMembershipRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createMembership(managerId, idempotencyKey, request));
    }

    @PostMapping("/v1/memberships/{membershipId}:revoke")
    public ResponseEntity<Void> revokeMembership(
            @RequestHeader("X-UACRF-Actor-Id") UUID actorId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @PathVariable UUID membershipId,
            @RequestParam(defaultValue = "Administrative revocation") String reason) {
        service.revokeMembership(actorId, tenantId, environmentId, membershipId, reason);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/v1/delegations/exchange")
    public DelegationExchangeResponse exchangeDelegation(@Valid @RequestBody DelegationExchangeRequest request) {
        return service.exchangeDelegation(request);
    }

    @PostMapping("/v1/tenants/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public TenantSignupResponse signupTenant(@Valid @RequestBody TenantSignupRequest request) {
        return service.signupTenant(request);
    }

    @GetMapping("/v1/invites")
    public List<InviteView> listInvites(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listInvites(tenantId, environmentId);
    }

    @PostMapping("/v1/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public InviteCreatedResponse createInvite(
            @RequestHeader(value = "X-UACRF-Actor-Id", defaultValue = "33333333-3333-7333-8333-333333333301") UUID actorId,
            @Valid @RequestBody CreateInviteRequest request) {
        return service.createInvite(actorId, request);
    }

    @PostMapping("/v1/invites/accept")
    public PrincipalView acceptInvite(@Valid @RequestBody AcceptInviteRequest request) {
        return service.acceptInvite(request);
    }

    @PostMapping("/v1/invites/{inviteId}:revoke")
    public InviteView revokeInvite(
            @PathVariable UUID inviteId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return service.revokeInvite(tenantId, environmentId, inviteId);
    }
}
