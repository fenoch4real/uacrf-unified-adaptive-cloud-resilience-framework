package io.uacrf.reporting.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.reporting.api.ReportingDomainException;
import io.uacrf.reporting.api.ReportingDtos.MeteringEventDto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * S14 Commercial Self-Serve Billing, Metered Invoicing, Stripe Checkout/Webhook Settlement,
 * and Automated ERP Push (completes FR-ONB-001, FR-PRD-005, FR-PRD-010, NFR-COM-001).
 */
@Service
public class CommercialBillingService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> VALID_SKUS = Set.of(
            "SKU-ASSESS", "SKU-CONTROL", "SKU-EVIDENCE", "SKU-RECOVER", "SKU-ADAPTIVE"
    );
    private static final Set<String> VALID_EDITIONS = Set.of(
            "ED-SAAS-MT", "ED-SAAS-DED", "ED-CUST-CLOUD", "ED-REG-BOUNDARY"
    );
    private static final Set<String> VALID_CYCLES = Set.of(
            "DIAGNOSTIC_14D", "MONTHLY", "ANNUAL"
    );
    private static final Map<String, PlanDefinition> PLAN_CATALOG = Map.of(
            "SKU-ASSESS", new PlanDefinition("SKU-ASSESS", "2-Week Diagnostic & P5 SPOF Audit", new BigDecimal("7500.00"), "1 Critical Journey, Read-Only 4-Cloud S03 Poll, Neo4j Topology & P1 RS256 Sealed Dossier"),
            "SKU-CONTROL", new PlanDefinition("SKU-CONTROL", "Continuous Resilience & Fail-Closed OPA Control", new BigDecimal("4000.00"), "24/7 Fail-Closed UNKNOWN Rule Engine, SLO Conflict Staging, OPA Policy Gate & Portal"),
            "SKU-EVIDENCE", new PlanDefinition("SKU-EVIDENCE", "Sovereign WORM Evidence & OSCAL Assurance Rooms", new BigDecimal("2500.00"), "Object-Lock WORM Vault, 13 Compliance Crosswalks, OSCAL 1.1.2 SSP & Auditor Portals"),
            "SKU-RECOVER", new PlanDefinition("SKU-RECOVER", "Bounded Two-Person Custody & 8-Layer Auto-Rollback", new BigDecimal("3500.00"), "409 Widening Protection, Single-Use JWS Tokens, Temporal Sagas & 8-Layer Probe Validation"),
            "SKU-ADAPTIVE", new PlanDefinition("SKU-ADAPTIVE", "Sector Governance, Safe AI Critics & Shadow ML Drift", new BigDecimal("3000.00"), "5 Critical Sector Caps, P7 Critic Dissent Preservation, Learn->Adapt & Shadow ML Forecasts")
    );

    private final JdbcTemplate jdbc;
    private final ReportingRepository reportingRepository;
    private final WebhookDeliveryDispatcher webhookDispatcher;
    private final RestClient stripeClient;
    private final boolean stripeLiveEnabled;
    private final String stripeApiKey;
    private final String stripeWebhookSecret;
    private final String publicBaseUrl;

    public CommercialBillingService(
            JdbcTemplate jdbc,
            ReportingRepository reportingRepository,
            WebhookDeliveryDispatcher webhookDispatcher,
            @Value("${uacrf.billing.stripe.live-enabled:false}") boolean stripeLiveEnabled,
            @Value("${uacrf.billing.stripe.api-key:}") String stripeApiKey,
            @Value("${uacrf.billing.stripe.webhook-secret:}") String stripeWebhookSecret,
            @Value("${uacrf.billing.public-base-url:http://localhost:8081}") String publicBaseUrl) {
        this.jdbc = jdbc;
        this.reportingRepository = reportingRepository;
        this.webhookDispatcher = webhookDispatcher;
        this.stripeLiveEnabled = stripeLiveEnabled;
        this.stripeApiKey = stripeApiKey != null ? stripeApiKey.trim() : "";
        this.stripeWebhookSecret = stripeWebhookSecret != null ? stripeWebhookSecret.trim() : "";
        this.publicBaseUrl = publicBaseUrl != null ? publicBaseUrl.trim() : "http://localhost:8081";
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(4000);
        factory.setReadTimeout(6000);
        this.stripeClient = RestClient.builder()
                .baseUrl("https://api.stripe.com")
                .requestFactory(factory)
                .build();
    }

    private static final RowMapper<SubscriptionDto> SUB_MAPPER = (rs, rowNum) -> new SubscriptionDto(
            rs.getObject("subscription_id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            rs.getObject("environment_id", UUID.class),
            rs.getString("sku_code"),
            rs.getString("edition_code"),
            rs.getString("billing_cycle"),
            rs.getString("plan_status"),
            rs.getBigDecimal("base_price_usd"),
            rs.getString("billing_email"),
            rs.getString("stripe_customer_id"),
            rs.getString("stripe_subscription_id"),
            rs.getBoolean("auto_erp_sync"),
            rs.getTimestamp("current_period_start").toInstant(),
            rs.getTimestamp("current_period_end").toInstant(),
            rs.getTimestamp("updated_at").toInstant()
    );

    private static final RowMapper<InvoiceDto> INVOICE_MAPPER = (rs, rowNum) -> new InvoiceDto(
            rs.getObject("invoice_id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            rs.getObject("environment_id", UUID.class),
            rs.getObject("subscription_id", UUID.class),
            rs.getString("invoice_number"),
            rs.getString("invoice_status"),
            rs.getBigDecimal("subtotal_usd"),
            rs.getBigDecimal("metered_overage_usd"),
            rs.getBigDecimal("total_usd"),
            rs.getString("currency"),
            parseLineItems(rs.getString("line_items_json")),
            rs.getString("checkout_url"),
            rs.getString("stripe_session_id"),
            rs.getString("stripe_payment_intent_id"),
            rs.getString("erp_sync_status"),
            toInstant(rs.getTimestamp("erp_synced_at")),
            rs.getTimestamp("issued_at").toInstant(),
            rs.getTimestamp("due_at").toInstant(),
            toInstant(rs.getTimestamp("paid_at")),
            rs.getString("payload_sha256")
    );

    public List<PlanDefinition> listPlans() {
        return List.of(
                PLAN_CATALOG.get("SKU-ASSESS"),
                PLAN_CATALOG.get("SKU-CONTROL"),
                PLAN_CATALOG.get("SKU-EVIDENCE"),
                PLAN_CATALOG.get("SKU-RECOVER"),
                PLAN_CATALOG.get("SKU-ADAPTIVE")
        );
    }

    public Map<String, Object> billingModeStatus() {
        boolean configured = stripeLiveEnabled && !stripeApiKey.isBlank();
        return Map.of(
                "stripeLiveEnabled", stripeLiveEnabled,
                "stripeKeyConfigured", !stripeApiKey.isBlank(),
                "stripeWebhookSecretConfigured", !stripeWebhookSecret.isBlank(),
                "mode", configured ? "STRIPE_LIVE_API" : "SANDBOX_CHECKOUT_SIMULATION",
                "nfrCom001SafetyIsolation", true
        );
    }

    public SubscriptionDto getSubscription(UUID tenantId, UUID environmentId) {
        List<SubscriptionDto> rows = jdbc.query("""
                SELECT * FROM reporting.billing_subscription
                WHERE tenant_id = ? AND environment_id = ?
                """, SUB_MAPPER, tenantId, environmentId);
        if (!rows.isEmpty()) {
            return rows.getFirst();
        }
        return new SubscriptionDto(
                null, tenantId, environmentId,
                "SKU-ASSESS", "ED-CUST-CLOUD", "DIAGNOSTIC_14D", "TRIAL",
                PLAN_CATALOG.get("SKU-ASSESS").monthlyOrBaseUsd(),
                "billing@customer.example", null, null, false,
                Instant.now(), Instant.now().plus(14, ChronoUnit.DAYS), Instant.now()
        );
    }

    @Transactional
    public SubscriptionDto upsertSubscription(UpsertSubscriptionRequest req) {
        String sku = req.skuCode().trim().toUpperCase(Locale.ROOT);
        String edition = req.editionCode().trim().toUpperCase(Locale.ROOT);
        String cycle = req.billingCycle().trim().toUpperCase(Locale.ROOT);
        if (!VALID_SKUS.contains(sku)) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_SKU", "Unsupported SKU: " + sku);
        }
        if (!VALID_EDITIONS.contains(edition)) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_EDITION", "Unsupported edition: " + edition);
        }
        if (!VALID_CYCLES.contains(cycle)) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_CYCLE", "Unsupported billing cycle: " + cycle);
        }

        BigDecimal basePrice = req.customBasePriceUsd() != null && req.customBasePriceUsd().compareTo(BigDecimal.ZERO) > 0
                ? req.customBasePriceUsd().setScale(2, RoundingMode.HALF_UP)
                : PLAN_CATALOG.get(sku).monthlyOrBaseUsd();

        List<SubscriptionDto> existing = jdbc.query("""
                SELECT * FROM reporting.billing_subscription
                WHERE tenant_id = ? AND environment_id = ?
                """, SUB_MAPPER, req.tenantId(), req.environmentId());

        UUID subId = existing.isEmpty() ? UUID.randomUUID() : existing.getFirst().subscriptionId();
        String stripeCust = existing.isEmpty() || existing.getFirst().stripeCustomerId() == null
                ? "cus_" + req.tenantId().toString().substring(0, 8)
                : existing.getFirst().stripeCustomerId();
        String status = req.planStatus() != null && !req.planStatus().isBlank()
                ? req.planStatus().trim().toUpperCase(Locale.ROOT)
                : "ACTIVE";

        Instant now = Instant.now();
        Instant periodEnd = "ANNUAL".equals(cycle)
                ? now.plus(365, ChronoUnit.DAYS)
                : ("DIAGNOSTIC_14D".equals(cycle) ? now.plus(14, ChronoUnit.DAYS) : now.plus(30, ChronoUnit.DAYS));

        if (existing.isEmpty()) {
            jdbc.update("""
                    INSERT INTO reporting.billing_subscription (
                        subscription_id, tenant_id, environment_id, sku_code, edition_code, billing_cycle,
                        plan_status, base_price_usd, billing_email, stripe_customer_id, auto_erp_sync,
                        current_period_start, current_period_end, updated_at
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                    """,
                    subId, req.tenantId(), req.environmentId(), sku, edition, cycle,
                    status, basePrice, req.billingEmail().trim(), stripeCust,
                    req.autoErpSync(), Timestamp.from(now), Timestamp.from(periodEnd));
        } else {
            jdbc.update("""
                    UPDATE reporting.billing_subscription
                    SET sku_code = ?, edition_code = ?, billing_cycle = ?, plan_status = ?,
                        base_price_usd = ?, billing_email = ?, auto_erp_sync = ?,
                        current_period_start = ?, current_period_end = ?, updated_at = now()
                    WHERE subscription_id = ?
                    """,
                    sku, edition, cycle, status, basePrice, req.billingEmail().trim(),
                    req.autoErpSync(), Timestamp.from(now), Timestamp.from(periodEnd), subId);
        }

        SubscriptionDto updated = getSubscription(req.tenantId(), req.environmentId());
        reportingRepository.insertOutbox(
                req.tenantId(), req.environmentId(), "reporting.subscription.updated",
                "BillingSubscription", updated.subscriptionId().toString(),
                UUID.randomUUID(), CanonicalJson.toJson(updated)
        );
        return updated;
    }

    public List<InvoiceDto> listInvoices(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT * FROM reporting.billing_invoice
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY issued_at DESC
                """, INVOICE_MAPPER, tenantId, environmentId);
    }

    @Transactional
    public InvoiceDto generateInvoice(UUID tenantId, UUID environmentId) {
        SubscriptionDto sub = ensurePersistedSubscription(tenantId, environmentId);
        List<MeteringEventDto> meters = reportingRepository.listMetering(tenantId, environmentId);

        List<InvoiceLineItem> lines = new ArrayList<>();
        BigDecimal subtotal = sub.basePriceUsd().setScale(2, RoundingMode.HALF_UP);
        lines.add(new InvoiceLineItem(
                sub.skuCode() + " (" + sub.editionCode() + " · " + sub.billingCycle() + " Base)",
                1L, "plan", subtotal, subtotal
        ));

        BigDecimal meteredTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        for (MeteringEventDto m : meters) {
            BigDecimal unitRate = unitRateForDimension(m.meterDimension());
            BigDecimal amount = unitRate.multiply(BigDecimal.valueOf(Math.max(0L, m.quantity())))
                    .setScale(2, RoundingMode.HALF_UP);
            if (amount.compareTo(BigDecimal.ZERO) > 0) {
                meteredTotal = meteredTotal.add(amount);
                lines.add(new InvoiceLineItem(
                        m.meterDimension() + " (" + m.cloudProvider() + ")",
                        m.quantity(), m.unit(), unitRate, amount
                ));
            }
        }

        BigDecimal total = subtotal.add(meteredTotal).setScale(2, RoundingMode.HALF_UP);
        UUID invoiceId = UUID.randomUUID();
        String invoiceNumber = "INV-" + Year.now().getValue() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
        String lineItemsJson = CanonicalJson.toJson(lines);
        String digest = CanonicalJson.digestObject(Map.of(
                "invoiceId", invoiceId.toString(),
                "invoiceNumber", invoiceNumber,
                "tenantId", tenantId.toString(),
                "environmentId", environmentId.toString(),
                "totalUsd", total.toPlainString(),
                "lines", lines
        ));

        jdbc.update("""
                INSERT INTO reporting.billing_invoice (
                    invoice_id, tenant_id, environment_id, subscription_id, invoice_number,
                    invoice_status, subtotal_usd, metered_overage_usd, total_usd, currency,
                    line_items_json, erp_sync_status, payload_sha256
                ) VALUES (?, ?, ?, ?, ?, 'OPEN', ?, ?, ?, 'USD', ?::jsonb, 'PENDING', ?)
                """,
                invoiceId, tenantId, environmentId, sub.subscriptionId(), invoiceNumber,
                subtotal, meteredTotal, total, lineItemsJson, digest);

        InvoiceDto created = findInvoice(invoiceId);
        reportingRepository.insertOutbox(
                tenantId, environmentId, "reporting.invoice.generated",
                "BillingInvoice", invoiceId.toString(), UUID.randomUUID(), CanonicalJson.toJson(created)
        );
        if (sub.autoErpSync()) {
            pushErpBillingSync(tenantId, environmentId);
            created = findInvoice(invoiceId);
        }
        return created;
    }

    @Transactional
    public InvoiceDto createCheckoutSession(UUID invoiceId, UUID tenantId, UUID environmentId) {
        InvoiceDto inv = findScopedInvoice(invoiceId, tenantId, environmentId);
        if ("PAID".equals(inv.invoiceStatus())) {
            return inv;
        }

        String sessionId;
        String checkoutUrl;
        if (stripeLiveEnabled && !stripeApiKey.isBlank()) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("mode", "payment");
            form.add("success_url", publicBaseUrl + "/settings/billing?paidInvoice=" + inv.invoiceId());
            form.add("cancel_url", publicBaseUrl + "/settings/billing?canceledInvoice=" + inv.invoiceId());
            form.add("client_reference_id", inv.invoiceId().toString());
            form.add("line_items[0][price_data][currency]", "usd");
            form.add("line_items[0][price_data][product_data][name]", "UACRF Invoice " + inv.invoiceNumber());
            form.add("line_items[0][price_data][unit_amount]",
                    String.valueOf(inv.totalUsd().multiply(BigDecimal.valueOf(100)).longValue()));
            form.add("line_items[0][quantity]", "1");
            form.add("metadata[tenantId]", tenantId.toString());
            form.add("metadata[environmentId]", environmentId.toString());
            form.add("metadata[invoiceId]", inv.invoiceId().toString());

            try {
                String body = stripeClient.post()
                        .uri("/v1/checkout/sessions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + stripeApiKey)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .body(String.class);
                JsonNode root = MAPPER.readTree(body);
                sessionId = root.path("id").asText("cs_live_" + UUID.randomUUID().toString().substring(0, 8));
                checkoutUrl = root.path("url").asText("/settings/billing?invoiceId=" + inv.invoiceId());
            } catch (Exception ex) {
                throw new ReportingDomainException(HttpStatus.BAD_GATEWAY, "STRIPE_CHECKOUT_FAILED",
                        "Unable to initialize Stripe Checkout session (safety controls unaffected per NFR-COM-001): " + ex.getMessage());
            }
        } else {
            sessionId = "cs_sandbox_" + inv.invoiceId().toString().substring(0, 12);
            checkoutUrl = "/settings/billing?checkoutSession=" + sessionId + "&invoiceId=" + inv.invoiceId();
        }

        jdbc.update("""
                UPDATE reporting.billing_invoice
                SET stripe_session_id = ?, checkout_url = ?
                WHERE invoice_id = ?
                """, sessionId, checkoutUrl, invoiceId);
        return findInvoice(invoiceId);
    }

    @Transactional
    public InvoiceDto markInvoicePaid(UUID invoiceId, UUID tenantId, UUID environmentId, String paymentReference) {
        InvoiceDto inv = findScopedInvoice(invoiceId, tenantId, environmentId);
        String ref = paymentReference != null && !paymentReference.isBlank()
                ? paymentReference.trim()
                : "pi_uacrf_" + invoiceId.toString().substring(0, 10);

        jdbc.update("""
                UPDATE reporting.billing_invoice
                SET invoice_status = 'PAID',
                    stripe_payment_intent_id = ?,
                    paid_at = COALESCE(paid_at, now())
                WHERE invoice_id = ?
                """, ref, invoiceId);

        jdbc.update("""
                UPDATE reporting.billing_subscription
                SET plan_status = 'ACTIVE', updated_at = now()
                WHERE subscription_id = ?
                """, inv.subscriptionId());

        InvoiceDto updated = findInvoice(invoiceId);
        reportingRepository.insertOutbox(
                tenantId, environmentId, "reporting.invoice.paid",
                "BillingInvoice", invoiceId.toString(), UUID.randomUUID(), CanonicalJson.toJson(updated)
        );
        return updated;
    }

    /**
     * Fails closed unless `uacrf.billing.stripe.webhook-secret` is configured, verifies HMAC-SHA256
     * `Stripe-Signature` (`t=<ts>,v1=<hex>`), and idempotently settles the matching invoice.
     */
    @Transactional
    public Map<String, Object> handleStripeWebhook(String rawPayload, String stripeSignatureHeader) {
        if (stripeWebhookSecret == null || stripeWebhookSecret.isBlank()) {
            throw new ReportingDomainException(HttpStatus.UNAUTHORIZED, "STRIPE_WEBHOOK_SECRET_NOT_CONFIGURED",
                    "Stripe webhook endpoint requires uacrf.billing.stripe.webhook-secret to be configured");
        }
        verifyStripeSignature(rawPayload, stripeSignatureHeader, stripeWebhookSecret);

        JsonNode event;
        try {
            event = MAPPER.readTree(rawPayload);
        } catch (Exception ex) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_JSON", "Malformed JSON webhook body");
        }

        String eventType = event.path("type").asText("");
        JsonNode dataObj = event.path("data").path("object");
        String invoiceIdStr = dataObj.path("metadata").path("invoiceId").asText(
                dataObj.path("client_reference_id").asText(""));
        String sessionId = dataObj.path("id").asText("");
        String paymentIntent = dataObj.path("payment_intent").asText("pi_stripe_" + UUID.randomUUID().toString().substring(0, 8));

        if (!("checkout.session.completed".equals(eventType) || "invoice.paid".equals(eventType))) {
            return Map.of("accepted", true, "eventType", eventType, "settled", false);
        }

        InvoiceDto target = null;
        if (!invoiceIdStr.isBlank()) {
            try {
                UUID iid = UUID.fromString(invoiceIdStr.trim());
                target = jdbc.query("SELECT * FROM reporting.billing_invoice WHERE invoice_id = ?", INVOICE_MAPPER, iid)
                        .stream().findFirst().orElse(null);
            } catch (IllegalArgumentException ignored) {
                // Fall back to stripe_session_id lookup below
            }
        }
        if (target == null && !sessionId.isBlank()) {
            target = jdbc.query("SELECT * FROM reporting.billing_invoice WHERE stripe_session_id = ?", INVOICE_MAPPER, sessionId)
                    .stream().findFirst().orElse(null);
        }

        if (target == null) {
            return Map.of("accepted", true, "eventType", eventType, "settled", false, "reason", "No matching invoice");
        }

        InvoiceDto settled = markInvoicePaid(target.invoiceId(), target.tenantId(), target.environmentId(), paymentIntent);
        return Map.of(
                "accepted", true,
                "eventType", eventType,
                "settled", true,
                "invoiceId", settled.invoiceId(),
                "invoiceNumber", settled.invoiceNumber(),
                "invoiceStatus", settled.invoiceStatus()
        );
    }

    @Transactional
    public Map<String, Object> pushErpBillingSync(UUID tenantId, UUID environmentId) {
        List<InvoiceDto> invoices = listInvoices(tenantId, environmentId);
        List<InvoiceDto> unsynced = invoices.stream()
                .filter(i -> !"PUSHED".equals(i.erpSyncStatus()))
                .toList();

        var deliveries = webhookDispatcher.dispatchEvent(
                tenantId,
                environmentId,
                "uacrf.billing.erp_synced",
                Map.of(
                        "invoiceCount", unsynced.size(),
                        "invoiceNumbers", unsynced.stream().map(InvoiceDto::invoiceNumber).toList(),
                        "totalBilledUsd", unsynced.stream().map(InvoiceDto::totalUsd).reduce(BigDecimal.ZERO, BigDecimal::add)
                )
        );

        boolean anyLiveDelivered = deliveries.stream().anyMatch(d -> "HTTP_DELIVERED".equals(d.deliveryMode()));
        boolean anyFailed = !deliveries.isEmpty() && deliveries.stream().allMatch(d -> "FAILED_BACKOFF".equals(d.deliveryMode()));
        String nextStatus = anyLiveDelivered ? "PUSHED" : (anyFailed ? "FAILED" : "DRY_RUN_LOGGED");

        for (InvoiceDto inv : unsynced) {
            jdbc.update("""
                    UPDATE reporting.billing_invoice
                    SET erp_sync_status = ?, erp_synced_at = now()
                    WHERE invoice_id = ?
                    """, nextStatus, inv.invoiceId());
        }

        return Map.of(
                "syncedCount", unsynced.size(),
                "erpSyncStatus", nextStatus,
                "webhookDeliveries", deliveries.size(),
                "syncedAt", Instant.now().toString()
        );
    }

    public static void verifyStripeSignature(String rawPayload, String sigHeader, String secret) {
        if (sigHeader == null || sigHeader.isBlank()) {
            throw new ReportingDomainException(HttpStatus.UNAUTHORIZED, "INVALID_STRIPE_SIGNATURE",
                    "Missing Stripe-Signature header");
        }
        String timestamp = null;
        List<String> signatures = new ArrayList<>();
        for (String part : sigHeader.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2) {
                if ("t".equals(kv[0])) {
                    timestamp = kv[1];
                } else if ("v1".equals(kv[0])) {
                    signatures.add(kv[1]);
                }
            }
        }
        if (timestamp == null || signatures.isEmpty()) {
            throw new ReportingDomainException(HttpStatus.UNAUTHORIZED, "INVALID_STRIPE_SIGNATURE",
                    "Malformed Stripe-Signature header");
        }
        String signedPayload = timestamp + "." + (rawPayload != null ? rawPayload : "");
        String expected = hmacSha256Hex(secret, signedPayload);
        boolean matched = signatures.stream().anyMatch(sig -> MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                sig.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
        ));
        if (!matched) {
            throw new ReportingDomainException(HttpStatus.UNAUTHORIZED, "INVALID_STRIPE_SIGNATURE",
                    "Stripe webhook HMAC-SHA256 signature verification failed");
        }
    }

    public static String computeStripeSignatureHeader(String payload, String secret, long epochSeconds) {
        String signedPayload = epochSeconds + "." + (payload != null ? payload : "");
        return "t=" + epochSeconds + ",v1=" + hmacSha256Hex(secret, signedPayload);
    }

    private SubscriptionDto ensurePersistedSubscription(UUID tenantId, UUID environmentId) {
        List<SubscriptionDto> rows = jdbc.query("""
                SELECT * FROM reporting.billing_subscription
                WHERE tenant_id = ? AND environment_id = ?
                """, SUB_MAPPER, tenantId, environmentId);
        if (!rows.isEmpty()) {
            return rows.getFirst();
        }
        return upsertSubscription(new UpsertSubscriptionRequest(
                tenantId, environmentId, "SKU-ASSESS", "ED-CUST-CLOUD",
                "DIAGNOSTIC_14D", "ACTIVE", null, "billing@customer.example", false
        ));
    }

    private InvoiceDto findInvoice(UUID invoiceId) {
        return jdbc.query("SELECT * FROM reporting.billing_invoice WHERE invoice_id = ?", INVOICE_MAPPER, invoiceId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ReportingDomainException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND",
                        "Invoice not found: " + invoiceId));
    }

    private InvoiceDto findScopedInvoice(UUID invoiceId, UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT * FROM reporting.billing_invoice
                WHERE invoice_id = ? AND tenant_id = ? AND environment_id = ?
                """, INVOICE_MAPPER, invoiceId, tenantId, environmentId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ReportingDomainException(HttpStatus.NOT_FOUND, "INVOICE_NOT_FOUND",
                        "Invoice not found for tenant/environment: " + invoiceId));
    }

    private static BigDecimal unitRateForDimension(String dimension) {
        if (dimension == null) {
            return new BigDecimal("10.00");
        }
        return switch (dimension.toUpperCase(Locale.ROOT)) {
            case "PROTECTED_SERVICE_ASSET" -> new BigDecimal("25.00");
            case "PROTECTED_AGENT_WORKLOAD" -> new BigDecimal("20.00");
            case "BOUNDED_RECOVERY" -> new BigDecimal("50.00");
            case "PROVIDER_CONNECTION" -> new BigDecimal("100.00");
            case "ASSURANCE_ROOM_ACCESS" -> new BigDecimal("150.00");
            case "CONTINUOUS_ASSURANCE_EVAL" -> new BigDecimal("2.50");
            default -> new BigDecimal("10.00");
        };
    }

    private static List<InvoiceLineItem> parseLineItems(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return MAPPER.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return List.of();
        }
    }

    private static Instant toInstant(Timestamp ts) {
        return ts != null ? ts.toInstant() : null;
    }

    private static String hmacSha256Hex(String secret, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Failed computing HMAC-SHA256", ex);
        }
    }

    public record PlanDefinition(
            String skuCode,
            String name,
            BigDecimal monthlyOrBaseUsd,
            String includedCapabilities
    ) {
    }

    public record SubscriptionDto(
            UUID subscriptionId,
            UUID tenantId,
            UUID environmentId,
            String skuCode,
            String editionCode,
            String billingCycle,
            String planStatus,
            BigDecimal basePriceUsd,
            String billingEmail,
            String stripeCustomerId,
            String stripeSubscriptionId,
            boolean autoErpSync,
            Instant currentPeriodStart,
            Instant currentPeriodEnd,
            Instant updatedAt
    ) {
    }

    public record UpsertSubscriptionRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String skuCode,
            @NotBlank String editionCode,
            @NotBlank String billingCycle,
            String planStatus,
            BigDecimal customBasePriceUsd,
            @NotBlank String billingEmail,
            boolean autoErpSync
    ) {
    }

    public record InvoiceLineItem(
            String description,
            long quantity,
            String unit,
            BigDecimal unitPriceUsd,
            BigDecimal amountUsd
    ) {
    }

    public record InvoiceDto(
            UUID invoiceId,
            UUID tenantId,
            UUID environmentId,
            UUID subscriptionId,
            String invoiceNumber,
            String invoiceStatus,
            BigDecimal subtotalUsd,
            BigDecimal meteredOverageUsd,
            BigDecimal totalUsd,
            String currency,
            List<InvoiceLineItem> lineItems,
            String checkoutUrl,
            String stripeSessionId,
            String stripePaymentIntentId,
            String erpSyncStatus,
            Instant erpSyncedAt,
            Instant issuedAt,
            Instant dueAt,
            Instant paidAt,
            String payloadSha256
    ) {
    }
}
