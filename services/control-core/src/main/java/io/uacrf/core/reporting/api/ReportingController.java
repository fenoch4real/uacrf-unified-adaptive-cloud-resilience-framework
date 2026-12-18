package io.uacrf.core.reporting.api;

import io.uacrf.core.reporting.api.ReportingDtos.*;
import io.uacrf.core.reporting.service.CommercialBillingService;
import io.uacrf.core.reporting.service.CommercialFinOpsService;
import io.uacrf.core.reporting.service.CommercialLifecycleService;
import io.uacrf.core.reporting.service.ComplianceAssuranceService;
import io.uacrf.core.reporting.service.EcosystemIntegrationService;
import io.uacrf.core.reporting.service.WebhookDeliveryDispatcher;
import io.uacrf.core.reporting.service.WebhookSubscriptionService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class ReportingController {

    private final ComplianceAssuranceService service;
    private final CommercialFinOpsService finOpsService;
    private final WebhookSubscriptionService webhookService;
    private final WebhookDeliveryDispatcher webhookDispatcher;
    private final CommercialLifecycleService lifecycleService;
    private final CommercialBillingService billingService;
    private final EcosystemIntegrationService ecosystemService;

    public ReportingController(ComplianceAssuranceService service,
                               CommercialFinOpsService finOpsService,
                               WebhookSubscriptionService webhookService,
                               WebhookDeliveryDispatcher webhookDispatcher,
                               CommercialLifecycleService lifecycleService,
                               CommercialBillingService billingService,
                               EcosystemIntegrationService ecosystemService) {
        this.service = service;
        this.finOpsService = finOpsService;
        this.webhookService = webhookService;
        this.webhookDispatcher = webhookDispatcher;
        this.lifecycleService = lifecycleService;
        this.billingService = billingService;
        this.ecosystemService = ecosystemService;
    }

    @GetMapping("/reporting/metering")
    public List<MeteringEventDto> listMetering(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listMetering(tenantId, environmentId);
    }

    @PostMapping("/reporting/metering")
    @ResponseStatus(HttpStatus.CREATED)
    public MeteringEventDto recordMetering(@Valid @RequestBody RecordMeteringRequest request) {
        return service.recordMetering(request);
    }

    @GetMapping("/reporting/crosswalk")
    public List<ComplianceControlMapping> complianceCrosswalk(@RequestParam(required = false) String framework) {
        return service.getComplianceCrosswalk(framework);
    }

    @GetMapping("/assurance-rooms")
    public List<AssuranceRoomSummaryDto> listAssuranceRooms(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listAssuranceRooms(tenantId, environmentId);
    }

    @PostMapping("/assurance-rooms")
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedAssuranceRoomResponse createAssuranceRoom(@Valid @RequestBody CreateAssuranceRoomRequest request) {
        return service.createAssuranceRoom(request);
    }

    @GetMapping("/assurance-rooms/{roomId}/bundle")
    public AssuranceEvidenceBundleDto getBundle(@PathVariable UUID roomId,
                                                @RequestParam(name = "token", required = false) String token) {
        return service.accessAssuranceBundle(roomId, token);
    }

    @GetMapping("/reporting/finops")
    public List<CommercialFinOpsService.FinOpsAllocationDto> listFinOps(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return finOpsService.listFinOps(tenantId, environmentId);
    }

    @PostMapping("/reporting/finops")
    @ResponseStatus(HttpStatus.CREATED)
    public CommercialFinOpsService.FinOpsAllocationDto recordFinOps(
            @Valid @RequestBody CommercialFinOpsService.RecordFinOpsRequest req) {
        return finOpsService.recordFinOpsCost(req);
    }

    @GetMapping("/reporting/pilots")
    public List<CommercialFinOpsService.PilotDto> listPilots(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return finOpsService.listPilots(tenantId, environmentId);
    }

    @GetMapping("/reporting/billing-isolation")
    public Map<String, Object> billingIsolationCheck(@RequestParam(defaultValue = "false") boolean billingReachable) {
        return finOpsService.verifyBillingOutageIsolation(billingReachable);
    }

    @GetMapping("/reporting/webhooks")
    public List<WebhookSubscriptionService.WebhookSubscriptionDto> listWebhooks(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return webhookService.listWebhooks(tenantId, environmentId);
    }

    @PostMapping("/reporting/webhooks")
    @ResponseStatus(HttpStatus.CREATED)
    public WebhookSubscriptionService.WebhookSubscriptionDto createWebhook(
            @Valid @RequestBody WebhookSubscriptionService.CreateWebhookRequest request) {
        return webhookService.createWebhook(request);
    }

    @PostMapping("/reporting/webhooks/{webhookId}/toggle")
    public WebhookSubscriptionService.WebhookSubscriptionDto toggleWebhook(
            @PathVariable UUID webhookId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam boolean enabled) {
        return webhookService.toggleWebhook(webhookId, tenantId, environmentId, enabled);
    }

    @PostMapping("/reporting/webhooks/{webhookId}/test")
    public WebhookSubscriptionService.WebhookSubscriptionDto testWebhook(
            @PathVariable UUID webhookId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return webhookService.testWebhook(webhookId, tenantId, environmentId);
    }

    @GetMapping("/reporting/webhooks/deliveries")
    public List<WebhookDeliveryDispatcher.WebhookDeliveryDto> listWebhookDeliveries(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return webhookDispatcher.listDeliveries(tenantId, environmentId);
    }

    @PostMapping("/reporting/webhooks/dispatch")
    public Map<String, Object> dispatchWebhookEvent(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam String eventType,
            @RequestBody(required = false) Map<String, Object> data) {
        var deliveries = webhookDispatcher.dispatchEvent(tenantId, environmentId, eventType, data);
        return Map.of("dispatchedCount", deliveries.size(), "deliveries", deliveries);
    }

    @GetMapping("/reporting/engagements")
    public List<CommercialLifecycleService.EngagementDto> listEngagements(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return lifecycleService.listEngagements(tenantId, environmentId);
    }

    @PostMapping("/reporting/engagements")
    @ResponseStatus(HttpStatus.CREATED)
    public CommercialLifecycleService.EngagementDto createEngagement(
            @Valid @RequestBody CommercialLifecycleService.CreateEngagementRequest req) {
        return lifecycleService.upsertEngagement(req);
    }

    @PostMapping("/reporting/engagements/{engagementId}/advance")
    public CommercialLifecycleService.EngagementDto advanceEngagement(
            @PathVariable UUID engagementId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam String targetStage) {
        return lifecycleService.advanceStage(engagementId, tenantId, environmentId, targetStage);
    }

    @GetMapping("/reporting/erp-export")
    public ResponseEntity<?> exportErp(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam(defaultValue = "csv") String format) {
        if ("json".equalsIgnoreCase(format)) {
            return ResponseEntity.ok(Map.of(
                    "engagements", lifecycleService.listEngagements(tenantId, environmentId),
                    "finops", finOpsService.listFinOps(tenantId, environmentId)
            ));
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"uacrf-erp-pnl.csv\"")
                .body(lifecycleService.exportErpCsv(tenantId, environmentId));
    }

    @GetMapping("/reporting/billing/plans")
    public List<CommercialBillingService.PlanDefinition> listBillingPlans() {
        return billingService.listPlans();
    }

    @GetMapping("/reporting/billing/status")
    public Map<String, Object> billingModeStatus(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) UUID environmentId) {
        return billingService.billingModeStatus(tenantId, environmentId);
    }

    @GetMapping("/reporting/billing/gateway-config")
    public CommercialBillingService.GatewayConfigDto getBillingGatewayConfig(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return billingService.getGatewayConfig(tenantId, environmentId);
    }

    @PostMapping("/reporting/billing/gateway-config")
    public CommercialBillingService.GatewayConfigDto updateBillingGatewayConfig(
            @Valid @RequestBody CommercialBillingService.UpdateGatewayConfigRequest request) {
        return billingService.updateGatewayConfig(request);
    }

    @GetMapping("/reporting/billing/subscription")
    public CommercialBillingService.SubscriptionDto getSubscription(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return billingService.getSubscription(tenantId, environmentId);
    }

    @PostMapping("/reporting/billing/subscription")
    public CommercialBillingService.SubscriptionDto upsertSubscription(
            @Valid @RequestBody CommercialBillingService.UpsertSubscriptionRequest request) {
        return billingService.upsertSubscription(request);
    }

    @GetMapping("/reporting/billing/invoices")
    public List<CommercialBillingService.InvoiceDto> listInvoices(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return billingService.listInvoices(tenantId, environmentId);
    }

    @PostMapping({"/reporting/billing/invoices/generate", "/reporting/billing/invoices:generate"})
    @ResponseStatus(HttpStatus.CREATED)
    public CommercialBillingService.InvoiceDto generateInvoice(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return billingService.generateInvoice(tenantId, environmentId);
    }

    @PostMapping("/reporting/billing/invoices/{invoiceId}/checkout")
    public CommercialBillingService.InvoiceDto createCheckoutSession(
            @PathVariable UUID invoiceId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return billingService.createCheckoutSession(invoiceId, tenantId, environmentId);
    }

    @PostMapping("/reporting/billing/invoices/{invoiceId}/mark-paid")
    public CommercialBillingService.InvoiceDto markInvoicePaid(
            @PathVariable UUID invoiceId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam(required = false) String paymentReference) {
        return billingService.markInvoicePaid(invoiceId, tenantId, environmentId, paymentReference);
    }

    @PostMapping("/reporting/billing/erp-push")
    public Map<String, Object> pushErpBillingSync(
            @RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return billingService.pushErpBillingSync(tenantId, environmentId);
    }

    @PostMapping("/reporting/billing/stripe-webhook")
    public Map<String, Object> handleStripeWebhook(
            @RequestBody String rawPayload,
            @RequestHeader(value = "Stripe-Signature", required = false) String stripeSignature) {
        return billingService.handleStripeWebhook(rawPayload, stripeSignature);
    }

    @GetMapping("/reporting/integrations/oncall-freeze")
    public EcosystemIntegrationService.OncallFreezeDto getOncallFreeze(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return ecosystemService.getOncallFreeze(tenantId, environmentId);
    }

    @PostMapping("/reporting/integrations/oncall-freeze")
    public EcosystemIntegrationService.OncallFreezeDto updateOncallFreeze(
            @Valid @RequestBody EcosystemIntegrationService.UpdateOncallFreezeRequest request) {
        return ecosystemService.updateOncallFreeze(request);
    }

    @PostMapping("/reporting/integrations/chatops-dispatch")
    public Map<String, Object> dispatchChatOpsOrTicket(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam(defaultValue = "SLACK_APPROVAL") String actionKind,
            @RequestParam(defaultValue = "P2/P3 Recovery Approval Request") String summaryTitle,
            @RequestParam(required = false) String referenceId) {
        return ecosystemService.dispatchChatOpsOrTicketAction(tenantId, environmentId, actionKind, summaryTitle, referenceId);
    }

    @GetMapping("/reporting/oscal-ssp")
    public ResponseEntity<Map<String, Object>> exportOscalSsp(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"uacrf-oscal-1.1.2-ssp.json\"")
                .body(lifecycleService.generateOscalSsp(tenantId, environmentId));
    }
}
