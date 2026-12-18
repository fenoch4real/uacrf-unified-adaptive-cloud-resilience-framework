package io.uacrf.core.identity;

import io.uacrf.core.identity.api.IdentityDomainException;
import io.uacrf.core.identity.api.IdentityDtos.*;
import io.uacrf.core.identity.service.IdentityAuthorityService;
import io.uacrf.outbox.TenantRlsSession;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = io.uacrf.core.ControlCoreApplication.class)
@Testcontainers
class IdentityServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private IdentityAuthorityService service;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private TransactionTemplate txTemplate;

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");
    private static final UUID ADMIN_ID = UUID.fromString("33333333-3333-7333-8333-333333333301");
    private static final UUID APPROVER_ID = UUID.fromString("33333333-3333-7333-8333-333333333302");
    private static final UUID MAYA_ID = UUID.fromString("33333333-3333-7333-8333-333333333303");

    @Test
    void enforcesSeparationOfDutiesOwnerEligibilityAndDelegationExchange() {
        // 1. Admission creates no memberships
        var admitted = service.admitPrincipal(ADMIN_ID, "admit-1", new AdmitPrincipalRequest(
                TENANT_ID, ENV_ID, "HUMAN", "http://localhost:8180/realms/uacrf",
                "luis.romero", "Luis Romero", "luis@uacrf.local"
        ));
        assertEquals("NONE", admitted.runtimeEffect());
        assertTrue(service.listEligibleOwners(TENANT_ID, ENV_ID).stream()
                .noneMatch(p -> p.principalId().equals(admitted.principalId())));

        // 2. Self-approval is prohibited
        assertThrows(IdentityDomainException.class, () -> service.createGrantDecision(MAYA_ID,
                new CreateGrantDecisionRequest(TENANT_ID, ENV_ID, MAYA_ID, "owner.eligible", "GLOBAL",
                        "APPROVE", "self", Instant.now().plusSeconds(3600))));

        // 3. Independent approval + distinct manager membership grant succeeds
        var decision = service.createGrantDecision(APPROVER_ID, new CreateGrantDecisionRequest(
                TENANT_ID, ENV_ID, MAYA_ID, "owner.eligible", "GLOBAL",
                "APPROVE", "Verified accountable human owner", Instant.now().plusSeconds(900)));

        // Approver cannot also act as membership manager
        assertThrows(IdentityDomainException.class, () -> service.createMembership(APPROVER_ID, "mem-bad",
                new CreateMembershipRequest(TENANT_ID, ENV_ID, MAYA_ID, "owner.eligible", "GLOBAL",
                        decision.grantDecisionId(), Instant.now().plusSeconds(86400))));

        var membership = service.createMembership(ADMIN_ID, "mem-ok-1", new CreateMembershipRequest(
                TENANT_ID, ENV_ID, MAYA_ID, "owner.eligible", "GLOBAL",
                decision.grantDecisionId(), Instant.now().plusSeconds(86400)));
        assertNotNull(membership.membershipId());

        // Single-use grant decision cannot be reused with a new idempotency key
        assertThrows(IdentityDomainException.class, () -> service.createMembership(ADMIN_ID, "mem-ok-2",
                new CreateMembershipRequest(TENANT_ID, ENV_ID, MAYA_ID, "owner.eligible", "GLOBAL",
                        decision.grantDecisionId(), Instant.now().plusSeconds(86400))));

        // 4. Eligible owner appears; delegation exchange grants owned capability and denies unowned one
        assertTrue(service.listEligibleOwners(TENANT_ID, ENV_ID).stream()
                .anyMatch(p -> p.principalId().equals(MAYA_ID)));

        var delegation = service.exchangeDelegation(new DelegationExchangeRequest(
                TENANT_ID, ENV_ID, MAYA_ID, "uacrf-s02", "GLOBAL", List.of("owner.eligible")));
        assertNotNull(delegation.token());
        assertEquals("uacrf-s02", delegation.audience());

        assertThrows(IdentityDomainException.class, () -> service.exchangeDelegation(
                new DelegationExchangeRequest(TENANT_ID, ENV_ID, MAYA_ID, "uacrf-s02", "GLOBAL",
                        List.of("catalog.service.write"))));

        // 5. PostgreSQL Row-Level Security blocks cross-tenant queries when running as non-superuser role
        txTemplate.executeWithoutResult(status -> {
            jdbc.execute("DO $$ BEGIN IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'uacrf_rls_app') THEN CREATE ROLE uacrf_rls_app NOINHERIT; END IF; END $$;");
            jdbc.execute("GRANT USAGE ON SCHEMA foundation TO uacrf_rls_app;");
            jdbc.execute("GRANT SELECT ON foundation.principal TO uacrf_rls_app;");
            jdbc.execute("SET LOCAL ROLE uacrf_rls_app;");

            TenantRlsSession.bindTenant(jdbc, TENANT_ID);
            Integer ownCount = jdbc.queryForObject("SELECT count(*) FROM foundation.principal", Integer.class);
            assertTrue(ownCount != null && ownCount >= 4);

            TenantRlsSession.bindTenant(jdbc, UUID.fromString("99999999-9999-7999-8999-999999999999"));
            Integer otherCount = jdbc.queryForObject("SELECT count(*) FROM foundation.principal", Integer.class);
            assertEquals(0, otherCount);
        });
    }

    @Test
    void createsCleanEnvironmentWithBootstrappedHumanOwners() {
        var created = service.createEnvironment(TENANT_ID, ADMIN_ID,
                new CreateEnvironmentRequest("aws-live-west", "AWS Live West", "PRODUCTION", null));
        assertTrue(created.production());
        assertEquals("APPROVAL_GATED", created.authorityTier());
        assertEquals("ACTIVE", created.status());

        var owners = service.listEligibleOwners(TENANT_ID, created.environmentId());
        assertFalse(owners.isEmpty());

        assertThrows(IdentityDomainException.class, () -> service.createEnvironment(TENANT_ID, ADMIN_ID,
                new CreateEnvironmentRequest("aws-live-west", "Duplicate", "STAGING", null)));
    }

    @Test
    void supportsSelfServeTenantSignupAndTokenizedInvites() {
        var org = service.signupTenant(new TenantSignupRequest(
                "Acme Global Payments", null, "Elena Vance", "elena@acme.example",
                "Marcus Chen", "marcus@acme.example"
        ));
        assertNotNull(org.tenantId());
        assertEquals(2, service.listEnvironments(org.tenantId()).size());
        assertFalse(service.listEligibleOwners(org.tenantId(), org.sandboxEnvironmentId()).isEmpty());

        // Teammate & external auditor tokenized single-use invites
        var inv = service.createInvite(org.adminPrincipalId(), new CreateInviteRequest(
                org.tenantId(), org.sandboxEnvironmentId(), "EXTERNAL_AUDITOR",
                "auditor@cpa-firm.example", "CPA External Auditor", "EXTERNAL_AUDITOR"
        ));
        assertTrue(inv.oneTimeToken().startsWith("inv_"));
        assertEquals("PENDING", inv.invite().inviteStatus());

        var admitted = service.acceptInvite(new AcceptInviteRequest(inv.oneTimeToken()));
        assertEquals("CPA External Auditor", admitted.displayName());
        assertEquals("invite:external-auditor", admitted.issuer());

        // Reuse of single-use invite token must fail cleanly
        IdentityDomainException reused = assertThrows(IdentityDomainException.class,
                () -> service.acceptInvite(new AcceptInviteRequest(inv.oneTimeToken())));
        assertEquals("INVITE_NOT_PENDING", reused.getCode());
    }
}
