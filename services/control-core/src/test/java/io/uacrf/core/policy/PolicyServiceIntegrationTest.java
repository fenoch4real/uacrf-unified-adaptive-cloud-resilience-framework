package io.uacrf.core.policy;

import io.uacrf.core.policy.api.PolicyDomainException;
import io.uacrf.core.policy.api.PolicyDtos.ApproveProposalRequest;
import io.uacrf.core.policy.api.PolicyDtos.IssueAuthorizationRequest;
import io.uacrf.core.policy.service.PolicyAuthorityService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = io.uacrf.core.ControlCoreApplication.class)
@Testcontainers
class PolicyServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    static GenericContainer<?> opa = new GenericContainer<>("openpolicyagent/opa:1.0.0")
            .withCopyFileToContainer(MountableFile.forHostPath("../../policies/baseline.rego"), "/policies/baseline.rego")
            .withCommand("run --server --addr=0.0.0.0:8181 /policies/baseline.rego")
            .withExposedPorts(8181)
            .waitingFor(Wait.forHttp("/health").forPort(8181));

    @DynamicPropertySource
    static void registerOpaProps(DynamicPropertyRegistry registry) {
        registry.add("uacrf.policy.opa.enabled", () -> "true");
        registry.add("uacrf.policy.opa.url",
                () -> "http://" + opa.getHost() + ":" + opa.getMappedPort(8181) + "/v1/data/uacrf/authz/decision");
    }

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");
    private static final UUID PROPOSAL_ID = UUID.fromString("dddd1111-1111-7111-8111-111111111101");
    private static final UUID PROPOSER_ID = UUID.fromString("33333333-3333-7333-8333-333333333301");
    private static final UUID OWNER_ID = UUID.fromString("33333333-3333-7333-8333-333333333303");

    @Autowired
    private PolicyAuthorityService service;

    @Autowired
    private io.uacrf.core.policy.service.BreakGlassService breakGlassService;

    @Test
    void enforcesSeparationOfDutiesP2GraphDeltaInvalidationAndP3SingleUseNonce() {
        // Proposer cannot approve own proposal
        PolicyDomainException selfEx = assertThrows(PolicyDomainException.class, () ->
                service.approveProposal(PROPOSAL_ID, PROPOSER_ID,
                        new ApproveProposalRequest(TENANT_ID, ENV_ID, "Luis Romero", "APPROVE")));
        assertEquals("SELF_APPROVAL_FORBIDDEN", selfEx.getCode());

        // Distinct owner approves proposal
        var approved = service.approveProposal(PROPOSAL_ID, OWNER_ID,
                new ApproveProposalRequest(TENANT_ID, ENV_ID, "Maya Chen", "APPROVE"));
        assertEquals("APPROVED", approved.approvalStatus());

        // P2 Material Graph Delta: widened blast radius invalidates authorization issuance
        PolicyDomainException deltaEx = assertThrows(PolicyDomainException.class, () ->
                service.issueBoundedAuthorization(PROPOSAL_ID, new IssueAuthorizationRequest(
                        TENANT_ID, ENV_ID, "rev-sample-local-0002", "sha256:sub-widened",
                        3, false, "k8s-rollback-adapter"
                )));
        assertEquals("MATERIAL_GRAPH_DELTA_INVALIDATED", deltaEx.getCode());

        // Immaterial delta issues RS256 single-use BoundedRecoveryAuthorization
        var auth = service.issueBoundedAuthorization(PROPOSAL_ID, new IssueAuthorizationRequest(
                TENANT_ID, ENV_ID, "rev-sample-local-0001", "sha256:sub-checkout-v43",
                1, false, "k8s-rollback-adapter"
        ));
        assertEquals("IMMATERIAL", auth.deltaClassification());
        assertNotNull(auth.jwsToken());

        // Single-use nonce consumes cleanly once and rejects replay
        service.consumeNonce(auth.nonce());
        PolicyDomainException replayEx = assertThrows(PolicyDomainException.class, () ->
                service.consumeNonce(auth.nonce()));
        assertEquals("NONCE_REPLAY_OR_EXPIRED", replayEx.getCode());

        // Live OPA Container evaluates baseline.rego for PREAUTHORIZED nonprod pattern
        var opaProposal = service.createProposal(PROPOSER_ID, new io.uacrf.core.policy.api.PolicyDtos.CreateProposalRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT",
                "Rollback nonprod", "v42", true, 1, "nonproduction", "Luis Romero",
                "rev-sample-local-0001", "sha256:sub-checkout-v43", "QUALIFIED", "Evaluated by live OPA"
        ));
        assertEquals("PREAUTHORIZED", opaProposal.policyOutcome());
        assertEquals("OPA_HTTP", opaProposal.evaluationEngine());
        assertEquals("baseline-1.0.0", opaProposal.policyVersion());
        assertNotNull(opaProposal.decisionInputDigest());
        assertTrue(opaProposal.decisionInputDigest().startsWith("sha256:"));
        assertTrue(opaProposal.policyReasons().contains("NONPROD_REVERSIBLE_CERTIFIED_PATTERN"));

        // Live OPA status probe reports enabled + reachable
        var status = service.getOpaStatus();
        assertTrue(status.opaEnabled());
        assertTrue(status.opaReachable());
        assertEquals("baseline-1.0.0", status.bundleVersion());

        // Live OPA denies irreversible action even when evidence is provisional
        PolicyDomainException irreversibleEx = assertThrows(PolicyDomainException.class, () ->
                service.createProposal(PROPOSER_ID, new io.uacrf.core.policy.api.PolicyDtos.CreateProposalRequest(
                        TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "DROP_STATE",
                        "Irreversible change", "v43", false, 1, "nonproduction", "Luis Romero",
                        "rev-sample-local-0001", "sha256:sub-checkout-v43", "PROVISIONAL", "Should deny",
                        "COMPLETE", true, null, false
                )));
        assertEquals("POLICY_DENIED", irreversibleEx.getCode());

        // Live OPA enforces tighter sectorMaxBlastRadius ceiling
        PolicyDomainException sectorCapEx = assertThrows(PolicyDomainException.class, () ->
                service.createProposal(PROPOSER_ID, new io.uacrf.core.policy.api.PolicyDtos.CreateProposalRequest(
                        TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "SCALE_OUT",
                        "Sector cap test", "v42", true, 2, "nonproduction", "Luis Romero",
                        "rev-sample-local-0001", "sha256:sub-checkout-v43", "QUALIFIED", "Exceeds sector cap",
                        "COMPLETE", true, 1, false
                )));
        assertEquals("POLICY_DENIED", sectorCapEx.getCode());

        // Live OPA requires distinct human approval when runbook is uncertified or graph is partial in nonprod
        var partialGraphProposal = service.createProposal(PROPOSER_ID, new io.uacrf.core.policy.api.PolicyDtos.CreateProposalRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT",
                "Partial graph check", "v42", true, 1, "nonproduction", "Luis Romero",
                "rev-sample-local-0001", "sha256:sub-checkout-v43", "QUALIFIED", "Partial reconciliation",
                "PARTIAL", true, null, false
        ));
        assertEquals("APPROVAL_REQUIRED", partialGraphProposal.policyOutcome());
        assertEquals("PENDING_APPROVAL", partialGraphProposal.approvalStatus());
        assertEquals("OPA_HTTP", partialGraphProposal.evaluationEngine());

        var uncertifiedProposal = service.createProposal(PROPOSER_ID, new io.uacrf.core.policy.api.PolicyDtos.CreateProposalRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT",
                "Uncertified runbook check", "v42", true, 1, "nonproduction", "Luis Romero",
                "rev-sample-local-0001", "sha256:sub-checkout-v43", "QUALIFIED", "Uncertified runbook",
                "COMPLETE", false, null, false
        ));
        assertEquals("APPROVAL_REQUIRED", uncertifiedProposal.policyOutcome());
        assertEquals("PENDING_APPROVAL", uncertifiedProposal.approvalStatus());

        // Strict fail-closed mode denies on OPA outage; non-strict dev mode falls back cleanly
        var strictEvaluator = new io.uacrf.core.policy.service.PolicyEvaluator(
                true, true, "http://127.0.0.1:1/v1/data/uacrf/authz/decision", 3, 250, "baseline-1.0.0");
        var strictVerdict = strictEvaluator.evaluate("nonproduction", "QUALIFIED", true, 1, true);
        assertEquals("DENY", strictVerdict.outcome());
        assertEquals("OPA_FAIL_CLOSED", strictVerdict.evaluationEngine());
        assertTrue(strictVerdict.reasons().contains("OPA_UNAVAILABLE_FAIL_CLOSED"));

        var devEvaluator = new io.uacrf.core.policy.service.PolicyEvaluator(
                true, false, "http://127.0.0.1:1/v1/data/uacrf/authz/decision", 3, 250, "baseline-1.0.0");
        var devVerdict = devEvaluator.evaluate("nonproduction", "QUALIFIED", true, 1, true);
        assertEquals("PREAUTHORIZED", devVerdict.outcome());
        assertEquals("JAVA_BASELINE", devVerdict.evaluationEngine());

        // FR-APR-002 Break-Glass requires MFA step-up & locks post-incident review
        PolicyDomainException mfaEx = assertThrows(PolicyDomainException.class, () ->
                breakGlassService.issueBreakGlass(new io.uacrf.core.policy.service.BreakGlassService.BreakGlassRequest(
                        TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT",
                        "Maya Chen", "Emergency Sev1 checkout outage", false, 30)));
        assertEquals("MFA_STEP_UP_REQUIRED", mfaEx.getCode());

        var bg = breakGlassService.issueBreakGlass(new io.uacrf.core.policy.service.BreakGlassService.BreakGlassRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "K8S_ROLLBACK_DEPLOYMENT",
                "Maya Chen", "Emergency Sev1 checkout outage", true, 30));
        assertEquals("REQUIRED_OPEN", bg.postIncidentReviewStatus());
        assertNotNull(bg.signedJwsGrant());

        // Pillar 3: Shift-Left CI/CD Gate blocks shared-fate SPOFs & approves clean multi-region PRs
        var blockedCi = service.evaluateCiGate(new io.uacrf.core.policy.api.PolicyDtos.CiGateRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "PRODUCTION",
                List.of("postgres-orders"), List.of("SHARED_KMS_KEY:us-east-1"),
                true, true, 1, true, 99.9
        ));
        assertEquals("BLOCK", blockedCi.decision());
        assertEquals(1, blockedCi.exitCode());
        assertFalse(blockedCi.sharedFateFindings().isEmpty());

        var cleanNonprodCi = service.evaluateCiGate(new io.uacrf.core.policy.api.PolicyDtos.CiGateRequest(
                TENANT_ID, ENV_ID, "urn:uacrf:svc:checkout", "nonproduction",
                List.of("postgres-orders"), List.of(),
                true, true, 1, true, 99.9
        ));
        assertEquals("ALLOW", cleanNonprodCi.decision());
        assertEquals(0, cleanNonprodCi.exitCode());

        // ChatOps callback fails closed unless signing secret is configured
        PolicyDomainException chatopsMissing = assertThrows(PolicyDomainException.class, () ->
                service.approveProposalViaChatOps("{}", "sha256=deadbeef",
                        new io.uacrf.core.policy.api.PolicyDtos.ChatOpsApproveRequest(
                                TENANT_ID, ENV_ID, UUID.randomUUID(), OWNER_ID, "Maya Chen", "APPROVE", "#inc-1")));
        assertEquals("CHATOPS_SECRET_NOT_CONFIGURED", chatopsMissing.getCode());

        // Dynamic target-scoped plan derivation & explicit plan overrides
        service.approveProposal(partialGraphProposal.proposalId(), UUID.randomUUID(),
                new io.uacrf.core.policy.api.PolicyDtos.ApproveProposalRequest(TENANT_ID, ENV_ID, "Maya Chen", "APPROVE"));
        var derivedAuth = service.issueBoundedAuthorization(partialGraphProposal.proposalId(),
                new IssueAuthorizationRequest(TENANT_ID, ENV_ID, "rev-sample-local-0001", "sha256:sub-checkout-v43",
                        1, false, "recovery-service"));
        assertEquals("val-plan-checkout", derivedAuth.envelope().validationPlanId());
        assertEquals("comp-k8s-rollback-deployment-checkout", derivedAuth.envelope().compensationPlanId());
        assertEquals(100, derivedAuth.envelope().maximumTrafficPercentage());

        var customAuth = service.issueBoundedAuthorization(partialGraphProposal.proposalId(),
                new IssueAuthorizationRequest(TENANT_ID, ENV_ID, "rev-sample-local-0001", "sha256:sub-checkout-v43",
                        1, false, "recovery-service", 15, "val-plan-custom", "comp-custom"));
        assertEquals(15, customAuth.envelope().maximumTrafficPercentage());
        assertEquals("val-plan-custom", customAuth.envelope().validationPlanId());
        assertEquals("comp-custom", customAuth.envelope().compensationPlanId());
    }
}
