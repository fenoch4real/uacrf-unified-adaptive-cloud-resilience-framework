package io.uacrf.core.reporting;

import io.uacrf.core.reporting.api.ReportingDomainException;
import io.uacrf.core.reporting.api.ReportingDtos.CreateAssuranceRoomRequest;
import io.uacrf.core.reporting.api.ReportingDtos.RecordMeteringRequest;
import io.uacrf.core.reporting.service.ComplianceAssuranceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(classes = io.uacrf.core.ControlCoreApplication.class, properties = "uacrf.billing.stripe.webhook-secret=whsec_test_secret")
@Testcontainers
class ReportingServiceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    private static final UUID TENANT_ID = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID ENV_ID = UUID.fromString("22222222-2222-7222-8222-222222222222");

    @Autowired
    private ComplianceAssuranceService service;

    @Autowired
    private io.uacrf.core.reporting.service.CommercialFinOpsService finOpsService;

    @Autowired
    private io.uacrf.core.reporting.service.WebhookSubscriptionService webhookService;

    @Autowired
    private io.uacrf.core.reporting.service.WebhookDeliveryDispatcher webhookDispatcher;

    @Autowired
    private io.uacrf.core.reporting.service.CommercialLifecycleService lifecycleService;

    @Autowired
    private io.uacrf.core.reporting.service.CommercialBillingService billingService;

    @Autowired
    private io.uacrf.core.reporting.service.EcosystemIntegrationService ecosystemService;

    @Autowired
    private javax.sql.DataSource dataSource;

    @Test
    void recordsCommercialMeteringCrosswalkAndWatermarkedAuditorAssuranceRooms() {
        var metered = service.recordMetering(new RecordMeteringRequest(
                TENANT_ID, ENV_ID, "BOUNDED_RECOVERY", "AZURE", 3, "executions"
        ));
        assertTrue(metered.eventDigest().startsWith("sha256:"));
        assertTrue(service.listMetering(TENANT_ID, ENV_ID).size() >= 4);

        var soc2Controls = service.getComplianceCrosswalk("SOC 2");
        assertEquals(3, soc2Controls.size());

        var room = service.createAssuranceRoom(new CreateAssuranceRoomRequest(
                TENANT_ID, ENV_ID, "Deloitte Assurance LLP", "auditor@deloitte.example",
                List.of("SOC 2", "ISO 27001", "EU DORA"), 24, "Maya Chen"
        ));
        assertTrue(room.watermarkText().contains("AUDITOR=DELOITTE ASSURANCE LLP"));
        assertTrue(room.bundleSha256().startsWith("sha256:"));

        var bundle = service.accessAssuranceBundle(room.roomId(), room.oneTimeAccessToken());
        assertEquals(room.bundleSha256(), bundle.bundleSha256());
        assertFalse(bundle.controls().isEmpty());

        ReportingDomainException badTokenEx = assertThrows(ReportingDomainException.class, () ->
                service.accessAssuranceBundle(room.roomId(), "wrong-token"));
        assertEquals("INVALID_ASSURANCE_TOKEN", badTokenEx.getCode());

        // FinOps quota alert, pilot lock & NFR-COM-001 billing-outage safety invariant
        var overQuota = finOpsService.recordFinOpsCost(
                new io.uacrf.core.reporting.service.CommercialFinOpsService.RecordFinOpsRequest(
                        TENANT_ID, ENV_ID, "AZURE", "MODEL",
                        new java.math.BigDecimal("650.00"), new java.math.BigDecimal("500.00")));
        assertTrue(overQuota.quotaExceeded());
        assertFalse(finOpsService.listPilots(TENANT_ID, ENV_ID).isEmpty());

        var outage = finOpsService.verifyBillingOutageIsolation(false);
        assertEquals(true, outage.get("tenantIsolationEnforced"));
        assertEquals(true, outage.get("opaFailClosedEnforced"));
        assertEquals("DEGRADED_BILLING_SAFETY_PRESERVED", outage.get("status"));

        assertInstanceOf(io.uacrf.outbox.TenantRlsDataSource.class, dataSource);

        // FR-UI-002 External customer webhook self-service + SSRF host block
        assertThrows(ReportingDomainException.class, () -> webhookService.createWebhook(
                new io.uacrf.core.reporting.service.WebhookSubscriptionService.CreateWebhookRequest(
                        TENANT_ID, ENV_ID, "Bad Metadata Hook", "http://169.254.169.254/latest/meta-data",
                        "uacrf.risk.state_changed", "sec", "Maya Chen")));

        var hook = webhookService.createWebhook(
                new io.uacrf.core.reporting.service.WebhookSubscriptionService.CreateWebhookRequest(
                        TENANT_ID, ENV_ID, "Datadog Audit Webhook", "https://hooks.customer.example/uacrf",
                        "uacrf.risk.state_changed,uacrf.recovery.completed", "hmac-secret-1", "Maya Chen"));
        assertTrue(hook.enabled());
        assertTrue(hook.signingSecretDigest().startsWith("sha256:"));

        var tested = webhookService.testWebhook(hook.webhookId(), TENANT_ID, ENV_ID);
        assertEquals("TEST_EVENT_SIGNED_OK", tested.lastDeliveryStatus());

        var deliveries = webhookDispatcher.dispatchEvent(
                TENANT_ID, ENV_ID, "uacrf.risk.state_changed", java.util.Map.of("service", "checkout", "state", "DEGRADED"));
        assertFalse(deliveries.isEmpty());
        assertTrue(deliveries.getFirst().signatureHeader().startsWith("sha256="));
        assertFalse(webhookDispatcher.listDeliveries(TENANT_ID, ENV_ID).isEmpty());

        var paused = webhookService.toggleWebhook(hook.webhookId(), TENANT_ID, ENV_ID, false);
        assertFalse(paused.enabled());

        // FR-PRD-002/006/008/010 + OSCAL 1.1.2 SSP generation
        var engagement = lifecycleService.upsertEngagement(
                new io.uacrf.core.reporting.service.CommercialLifecycleService.CreateEngagementRequest(
                        TENANT_ID, ENV_ID, "Mercer Global Health", "Healthcare", "VP Eng", "SRE Lead",
                        "Cross-region clinical intake", "Patient Check-In", "Datadog, Terraform", "None",
                        "Alice", "Bob", "SecOps", "Probe Lead", "SRE", "CISO",
                        null, null,
                        new java.math.BigDecimal("20"), new java.math.BigDecimal("3000.00"),
                        new java.math.BigDecimal("1000.00"), new java.math.BigDecimal("25000.00")));
        assertEquals(new java.math.BigDecimal("21000.00"), engagement.netMarginUsd());
        var active = lifecycleService.advanceStage(engagement.engagementId(), TENANT_ID, ENV_ID, "ACTIVE");
        assertEquals("ACTIVE", active.onboardingStage());
        String csv = lifecycleService.exportErpCsv(TENANT_ID, ENV_ID);
        assertTrue(csv.contains("Mercer Global Health"));
        var ssp = lifecycleService.generateOscalSsp(TENANT_ID, ENV_ID);
        assertTrue(ssp.containsKey("system-security-plan"));
        assertTrue(String.valueOf(ssp.get("manifestSha256")).startsWith("sha256:"));

        // Expanded 13-framework technical compliance crosswalk verification
        var allCrosswalk = service.getComplianceCrosswalk(null);
        assertTrue(allCrosswalk.size() >= 15);
        assertTrue(allCrosswalk.stream().anyMatch(c -> "PCI DSS v4.0".equals(c.framework())));
        assertTrue(allCrosswalk.stream().anyMatch(c -> "NIST AI RMF / EU AI Act".equals(c.framework())));
        assertTrue(allCrosswalk.stream().anyMatch(c -> "EU NIS2 / NERC CIP".equals(c.framework())));
        assertTrue(allCrosswalk.stream().anyMatch(c -> "ISO 22301".equals(c.framework())));
        assertTrue(allCrosswalk.stream().anyMatch(c -> "GDPR / CCPA".equals(c.framework())));
        assertTrue(allCrosswalk.stream().anyMatch(c -> "NIST SSDF / SLSA".equals(c.framework())));
    }

    @Test
    void supportsSelfServeSubscriptionsMeteredInvoicingErpSyncAndStripeHmacWebhooks() {
        assertEquals(5, billingService.listPlans().size());
        var seededSub = billingService.getSubscription(TENANT_ID, ENV_ID);
        assertEquals("SKU-CONTROL", seededSub.skuCode());

        var updatedSub = billingService.upsertSubscription(
                new io.uacrf.core.reporting.service.CommercialBillingService.UpsertSubscriptionRequest(
                        TENANT_ID, ENV_ID, "SKU-RECOVER", "ED-CUST-CLOUD", "ANNUAL",
                        "ACTIVE", null, "billing@northstar-payments.example", true));
        assertEquals("SKU-RECOVER", updatedSub.skuCode());
        assertEquals(new java.math.BigDecimal("3500.00"), updatedSub.basePriceUsd());

        var inv = billingService.generateInvoice(TENANT_ID, ENV_ID);
        assertEquals("OPEN", inv.invoiceStatus());
        assertTrue(inv.lineItems().size() >= 2);
        assertTrue(inv.totalUsd().compareTo(new java.math.BigDecimal("3500.00")) > 0);
        assertEquals("DRY_RUN_LOGGED", inv.erpSyncStatus());

        var checkoutInv = billingService.createCheckoutSession(inv.invoiceId(), TENANT_ID, ENV_ID);
        assertNotNull(checkoutInv.stripeSessionId());
        assertTrue(checkoutInv.checkoutUrl().contains("invoiceId=" + inv.invoiceId()));

        String webhookPayload = """
                {"type":"checkout.session.completed","data":{"object":{"id":"%s","payment_intent":"pi_test_123","metadata":{"invoiceId":"%s"}}}}
                """.formatted(checkoutInv.stripeSessionId(), inv.invoiceId());

        // HMAC-SHA256 verification catches tampered signatures and accepts valid Stripe signatures
        String validSig = io.uacrf.core.reporting.service.CommercialBillingService.computeStripeSignatureHeader(
                webhookPayload, "whsec_test_secret", java.time.Instant.now().getEpochSecond());
        ReportingDomainException badWebhook = assertThrows(ReportingDomainException.class, () ->
                billingService.handleStripeWebhook(webhookPayload, "t=1733400000,v1=deadbeef"));
        assertEquals("INVALID_STRIPE_SIGNATURE", badWebhook.getCode());

        var settled = billingService.handleStripeWebhook(webhookPayload, validSig);
        assertEquals(true, settled.get("settled"));
        assertEquals("PAID", settled.get("invoiceStatus"));

        // UI-editable Test & Live Stripe credentials: encrypted at rest, masked in DTOs, validated by prefix
        assertThrows(ReportingDomainException.class, () ->
                billingService.updateGatewayConfig(new io.uacrf.core.reporting.service.CommercialBillingService.UpdateGatewayConfigRequest(
                        TENANT_ID, ENV_ID, "STRIPE_TEST", "sk_live_wrong_prefix", "", "", "", "http://localhost:8081", false, false
                )));
        var gw = billingService.updateGatewayConfig(new io.uacrf.core.reporting.service.CommercialBillingService.UpdateGatewayConfigRequest(
                TENANT_ID, ENV_ID, "STRIPE_TEST",
                "sk_test_51UnitMockSecretKey9876", "whsec_unit_test_secret_4321",
                "sk_live_51UnitMockLiveKey5555", "whsec_unit_live_secret_8888",
                "http://localhost:8081/", false, false
        ));
        assertEquals("STRIPE_TEST", gw.stripeMode());
        assertTrue(gw.testKeyConfigured());
        assertTrue(gw.liveKeyConfigured());
        assertTrue(gw.testApiKeyHint().contains("9876"));
        assertFalse(gw.testApiKeyHint().contains("UnitMock"));
        assertTrue(gw.liveApiKeyHint().contains("5555"));
        assertEquals("http://localhost:8081", gw.publicBaseUrl());

        // DB-stored test webhook secret also authenticates Stripe webhook HMAC-SHA256 cleanly
        var secondInv = billingService.generateInvoice(TENANT_ID, ENV_ID);
        String uiWebhookPayload = """
                {"type":"invoice.paid","livemode":false,"data":{"object":{"payment_intent":"pi_ui_456","metadata":{"invoiceId":"%s"}}}}
                """.formatted(secondInv.invoiceId());
        String uiValidSig = io.uacrf.core.reporting.service.CommercialBillingService.computeStripeSignatureHeader(
                uiWebhookPayload, "whsec_unit_test_secret_4321", java.time.Instant.now().getEpochSecond());
        var uiSettled = billingService.handleStripeWebhook(uiWebhookPayload, uiValidSig);
        assertEquals("PAID", uiSettled.get("invoiceStatus"));

        var cleared = billingService.updateGatewayConfig(new io.uacrf.core.reporting.service.CommercialBillingService.UpdateGatewayConfigRequest(
                TENANT_ID, ENV_ID, "SANDBOX_SIMULATION", "", "", "", "", "http://localhost:8081", true, true
        ));
        assertEquals("SANDBOX_SIMULATION", cleared.stripeMode());
        assertFalse(cleared.testKeyConfigured());
        assertFalse(cleared.liveKeyConfigured());

        // Pillar 3: Slack Blocks / Jira channels + On-Call & P1 Change Freeze toggle
        var slackSub = webhookService.createWebhook(new io.uacrf.core.reporting.service.WebhookSubscriptionService.CreateWebhookRequest(
                TENANT_ID, ENV_ID, "Slack #inc-resilience", "https://hooks.slack.example/services/T00/B00/XYZ",
                "uacrf.recovery.approval_requested,uacrf.learning.ticket_sync", "sec_slack", "Maya Chen", "SLACK_BLOCKS"
        ));
        assertEquals("SLACK_BLOCKS", slackSub.channelType());

        var chatDispatch = ecosystemService.dispatchChatOpsOrTicketAction(
                TENANT_ID, ENV_ID, "SLACK_APPROVAL", "Rollback Checkout v42", "prop-123");
        assertTrue((Integer) chatDispatch.get("deliveriesDispatched") >= 1);

        var freezeOn = ecosystemService.updateOncallFreeze(
                new io.uacrf.core.reporting.service.EcosystemIntegrationService.UpdateOncallFreezeRequest(
                        TENANT_ID, ENV_ID, "PAGERDUTY", true, "INC-9001", "oncall@acme.example", "P1 payment latency"));
        assertTrue(freezeOn.freezeActive());
        assertEquals("INC-9001", freezeOn.activeIncidentRef());

        // Deployment-configurable SKU pricing overrides
        billingService.applyCatalogOverrides("{\"SKU-RECOVER\":9900}");
        var overriddenPlans = billingService.listPlans();
        var recoverPlan = overriddenPlans.stream().filter(p -> p.skuCode().equals("SKU-RECOVER")).findFirst().orElseThrow();
        assertEquals(new java.math.BigDecimal("9900.00"), recoverPlan.monthlyOrBaseUsd());
        billingService.applyCatalogOverrides("");
    }
}
