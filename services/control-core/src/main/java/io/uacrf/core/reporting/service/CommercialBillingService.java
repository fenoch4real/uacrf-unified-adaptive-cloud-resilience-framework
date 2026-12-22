package io.uacrf.core.reporting.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.core.reporting.api.ReportingDomainException;
import io.uacrf.core.reporting.api.ReportingDtos.MeteringEventDto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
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

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
    private volatile Map<String, PlanDefinition> effectiveCatalog = null;
    private static final Set<String> VALID_SKUS = Set.of(
            "SKU-ASSESS", "SKU-CONTROL", "SKU-EVIDENCE", "SKU-RECOVER", "SKU-ADAPTIVE"
    );
    private static final Set<String> VALID_EDITIONS = Set.of(
            "ED-SAAS-MT", "ED-SAAS-DED", "ED-CUST-CLOUD", "ED-REG-BOUNDARY"
    );
    private static final Set<String> VALID_CYCLES = Set.of(
            "DIAGNOSTIC_14D", "MONTHLY", "ANNUAL"
    );
    private static final Set<String> VALID_STRIPE_MODES = Set.of(
            "SANDBOX_SIMULATION", "STRIPE_TEST", "STRIPE_LIVE"
    );
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Map<String, PlanDefinition> PLAN_CATALOG = Map.of(
            "SKU-ASSESS", new PlanDefinition("SKU-ASSESS", "2-Week Diagnostic & P5 SPOF Audit", new BigDecimal("7500.00"), "1 Critical Journey, Read-Only 4-Cloud S03 Poll, Neo4j Topology & P1 RS256 Sealed Dossier"),
            "SKU-CONTROL", new PlanDefinition("SKU-CONTROL", "Continuous Resilience & Zero-Assumption OPA Control", new BigDecimal("4000.00"), "24/7 Zero-Assumption UNKNOWN Rule Engine, SLO Conflict Staging, OPA Policy Gate & Portal"),
            "SKU-EVIDENCE", new PlanDefinition("SKU-EVIDENCE", "Sovereign WORM Evidence & OSCAL Assurance Rooms", new BigDecimal("2500.00"), "Object-Lock WORM Vault, 13 Compliance Crosswalks, OSCAL 1.1.2 SSP & Auditor Portals"),
            "SKU-RECOVER", new PlanDefinition("SKU-RECOVER", "Bounded Two-Person Custody & 8-Layer Auto-Rollback", new BigDecimal("3500.00"), "409 Widening Protection, Single-Use JWS Tokens, Temporal Sagas & 8-Layer Probe Validation"),
            "SKU-ADAPTIVE", new PlanDefinition("SKU-ADAPTIVE", "Sector Governance, Safe AI Critics & Shadow ML Drift", new BigDecimal("3000.00"), "6 Sector Profiles (5 Critical + Enterprise), P7 Critic Dissent Preservation, Learn->Adapt & Shadow ML Forecasts")
    );

    private final JdbcTemplate jdbc;
    private final ReportingRepository reportingRepository;
    private final WebhookDeliveryDispatcher webhookDispatcher;
    private final RestClient stripeClient;
    private final boolean stripeLiveEnabled;
    private final String stripeApiKey;
    private final String stripeWebhookSecret;
    private final String publicBaseUrl;
    private final SecretKeySpec configAesKey;

    @Autowired
    public CommercialBillingService(
            JdbcTemplate jdbc,
            ReportingRepository reportingRepository,
            WebhookDeliveryDispatcher webhookDispatcher,
            @Value("${uacrf.billing.stripe.live-enabled:false}") boolean stripeLiveEnabled,
            @Value("${uacrf.billing.stripe.api-key:}") String stripeApiKey,
            @Value("${uacrf.billing.stripe.webhook-secret:}") String stripeWebhookSecret,
            @Value("${uacrf.billing.public-base-url:http://localhost:8081}") String publicBaseUrl,
            @Value("${uacrf.billing.config-encryption-key:uacrf-dev-billing-seal-key-rotate-in-prod}") String configEncryptionKey) {
        this.jdbc = jdbc;
        this.reportingRepository = reportingRepository;
        this.webhookDispatcher = webhookDispatcher;
        this.stripeLiveEnabled = stripeLiveEnabled;
        this.stripeApiKey = stripeApiKey != null ? stripeApiKey.trim() : "";
        this.stripeWebhookSecret = stripeWebhookSecret != null ? stripeWebhookSecret.trim() : "";
        this.publicBaseUrl = normalizeBaseUrl(publicBaseUrl, "http://localhost:8081");
        this.configAesKey = deriveAesKey(configEncryptionKey);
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

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void applyCatalogOverrides(@Value("${uacrf.billing.catalog-overrides-json:}") String catalogOverridesJson) {
        if (catalogOverridesJson == null || catalogOverridesJson.isBlank()) {
            this.effectiveCatalog = null;
            return;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode root = MAPPER.readTree(catalogOverridesJson);
            if (root == null || !root.isObject()) {
                return;
            }
            Map<String, PlanDefinition> updated = new java.util.LinkedHashMap<>(PLAN_CATALOG);
            root.fields().forEachRemaining(entry -> {
                String skuKey = entry.getKey() == null ? "" : entry.getKey().trim().toUpperCase(Locale.ROOT);
                PlanDefinition existing = updated.get(skuKey);
                if (existing == null) {
                    return;
                }
                com.fasterxml.jackson.databind.JsonNode val = entry.getValue();
                BigDecimal overridePrice = existing.monthlyOrBaseUsd();
                String overrideName = existing.name();
                if (val != null && val.isNumber()) {
                    BigDecimal candidate = val.decimalValue();
                    if (candidate.compareTo(BigDecimal.ZERO) > 0) {
                        overridePrice = candidate.setScale(2, RoundingMode.HALF_UP);
                    }
                } else if (val != null && val.isObject()) {
                    if (val.has("monthlyOrBaseUsd") && val.get("monthlyOrBaseUsd").isNumber()) {
                        BigDecimal candidate = val.get("monthlyOrBaseUsd").decimalValue();
                        if (candidate.compareTo(BigDecimal.ZERO) > 0) {
                            overridePrice = candidate.setScale(2, RoundingMode.HALF_UP);
                        }
                    }
                    if (val.hasNonNull("name") && !val.get("name").asText().isBlank()) {
                        overrideName = val.get("name").asText().trim();
                    }
                }
                updated.put(skuKey, new PlanDefinition(skuKey, overrideName, overridePrice, existing.includedCapabilities()));
            });
            this.effectiveCatalog = Map.copyOf(updated);
        } catch (Exception ex) {
            org.slf4j.LoggerFactory.getLogger(CommercialBillingService.class)
                    .warn("Ignoring malformed uacrf.billing.catalog-overrides-json: {}", ex.getMessage());
            this.effectiveCatalog = null;
        }
    }

    private PlanDefinition resolvePlan(String sku) {
        Map<String, PlanDefinition> active = this.effectiveCatalog;
        if (active != null && active.containsKey(sku)) {
            return active.get(sku);
        }
        return PLAN_CATALOG.get(sku);
    }

    public List<PlanDefinition> listPlans() {
        return List.of(
                resolvePlan("SKU-ASSESS"),
                resolvePlan("SKU-CONTROL"),
                resolvePlan("SKU-EVIDENCE"),
                resolvePlan("SKU-RECOVER"),
                resolvePlan("SKU-ADAPTIVE")
        );
    }

    public Map<String, Object> billingModeStatus() {
        return billingModeStatus(null, null);
    }

    public Map<String, Object> billingModeStatus(UUID tenantId, UUID environmentId) {
        if (tenantId != null && environmentId != null) {
            GatewayConfigDto cfg = getGatewayConfig(tenantId, environmentId);
            boolean activeLiveOrTest = "STRIPE_TEST".equals(cfg.stripeMode()) || "STRIPE_LIVE".equals(cfg.stripeMode());
            boolean activeKeyPresent = "STRIPE_LIVE".equals(cfg.stripeMode())
                    ? cfg.liveKeyConfigured()
                    : ("STRIPE_TEST".equals(cfg.stripeMode()) && cfg.testKeyConfigured());
            boolean activeWebhookPresent = "STRIPE_LIVE".equals(cfg.stripeMode())
                    ? cfg.liveWebhookSecretConfigured()
                    : ("STRIPE_TEST".equals(cfg.stripeMode())
                        ? cfg.testWebhookSecretConfigured()
                        : (cfg.testWebhookSecretConfigured() || cfg.liveWebhookSecretConfigured()));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("stripeLiveEnabled", activeLiveOrTest);
            out.put("stripeMode", cfg.stripeMode());
            out.put("mode", cfg.stripeMode());
            out.put("stripeKeyConfigured", activeKeyPresent);
            out.put("stripeWebhookSecretConfigured", activeWebhookPresent);
            out.put("testKeyConfigured", cfg.testKeyConfigured());
            out.put("testWebhookSecretConfigured", cfg.testWebhookSecretConfigured());
            out.put("liveKeyConfigured", cfg.liveKeyConfigured());
            out.put("liveWebhookSecretConfigured", cfg.liveWebhookSecretConfigured());
            out.put("publicBaseUrl", cfg.publicBaseUrl());
            out.put("configSource", cfg.configSource());
            out.put("nfrCom001SafetyIsolation", true);
            return out;
        }
        boolean envTestKey = isTestStripeKey(stripeApiKey);
        boolean envLiveKey = isLiveStripeKey(stripeApiKey);
        String defaultMode = stripeLiveEnabled && !stripeApiKey.isBlank()
                ? (envLiveKey ? "STRIPE_LIVE" : "STRIPE_TEST")
                : "SANDBOX_CHECKOUT_SIMULATION";
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stripeLiveEnabled", stripeLiveEnabled);
        out.put("stripeMode", defaultMode);
        out.put("mode", defaultMode.equals("SANDBOX_CHECKOUT_SIMULATION") ? "SANDBOX_CHECKOUT_SIMULATION" : "STRIPE_LIVE_API");
        out.put("stripeKeyConfigured", !stripeApiKey.isBlank());
        out.put("stripeWebhookSecretConfigured", !stripeWebhookSecret.isBlank());
        out.put("testKeyConfigured", envTestKey);
        out.put("liveKeyConfigured", envLiveKey);
        out.put("publicBaseUrl", publicBaseUrl);
        out.put("configSource", !stripeApiKey.isBlank() || !stripeWebhookSecret.isBlank() ? "ENVIRONMENT" : "SANDBOX_DEFAULT");
        out.put("nfrCom001SafetyIsolation", true);
        return out;
    }

    public GatewayConfigDto getGatewayConfig(UUID tenantId, UUID environmentId) {
        ResolvedGateway resolved = resolveGateway(tenantId, environmentId);
        return toGatewayConfigDto(tenantId, environmentId, resolved);
    }

    @Transactional
    public GatewayConfigDto updateGatewayConfig(UpdateGatewayConfigRequest req) {
        String requestedMode = req.stripeMode().trim().toUpperCase(Locale.ROOT);
        if (!VALID_STRIPE_MODES.contains(requestedMode)) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_STRIPE_MODE",
                    "Unsupported Stripe mode: " + requestedMode);
        }

        String nextBaseUrl = normalizeBaseUrl(req.publicBaseUrl(), this.publicBaseUrl);
        StoredGatewayRow existing = findGatewayRow(req.tenantId(), req.environmentId());

        String nextTestKeyEnc = existing != null ? existing.testApiKeyEnc() : null;
        String nextTestKeyHint = existing != null ? existing.testApiKeyHint() : null;
        String nextTestWhEnc = existing != null ? existing.testWebhookSecretEnc() : null;
        String nextTestWhHint = existing != null ? existing.testWebhookSecretHint() : null;
        if (req.clearTestSecrets()) {
            nextTestKeyEnc = null;
            nextTestKeyHint = null;
            nextTestWhEnc = null;
            nextTestWhHint = null;
        }
        if (req.testApiKey() != null && !req.testApiKey().isBlank()) {
            String key = req.testApiKey().trim();
            if (!isTestStripeKey(key)) {
                throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_TEST_STRIPE_KEY",
                        "Test secret key must start with sk_test_ or rk_test_");
            }
            nextTestKeyEnc = encryptSecret(key);
            nextTestKeyHint = maskSecret(key, 8);
        }
        if (req.testWebhookSecret() != null && !req.testWebhookSecret().isBlank()) {
            String wh = req.testWebhookSecret().trim();
            if (!wh.startsWith("whsec_")) {
                throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_STRIPE_WEBHOOK_SECRET",
                        "Stripe webhook signing secret must start with whsec_");
            }
            nextTestWhEnc = encryptSecret(wh);
            nextTestWhHint = maskSecret(wh, 6);
        }

        String nextLiveKeyEnc = existing != null ? existing.liveApiKeyEnc() : null;
        String nextLiveKeyHint = existing != null ? existing.liveApiKeyHint() : null;
        String nextLiveWhEnc = existing != null ? existing.liveWebhookSecretEnc() : null;
        String nextLiveWhHint = existing != null ? existing.liveWebhookSecretHint() : null;
        if (req.clearLiveSecrets()) {
            nextLiveKeyEnc = null;
            nextLiveKeyHint = null;
            nextLiveWhEnc = null;
            nextLiveWhHint = null;
        }
        if (req.liveApiKey() != null && !req.liveApiKey().isBlank()) {
            String key = req.liveApiKey().trim();
            if (!isLiveStripeKey(key)) {
                throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_LIVE_STRIPE_KEY",
                        "Live secret key must start with sk_live_ or rk_live_");
            }
            nextLiveKeyEnc = encryptSecret(key);
            nextLiveKeyHint = maskSecret(key, 8);
        }
        if (req.liveWebhookSecret() != null && !req.liveWebhookSecret().isBlank()) {
            String wh = req.liveWebhookSecret().trim();
            if (!wh.startsWith("whsec_")) {
                throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_STRIPE_WEBHOOK_SECRET",
                        "Stripe webhook signing secret must start with whsec_");
            }
            nextLiveWhEnc = encryptSecret(wh);
            nextLiveWhHint = maskSecret(wh, 6);
        }

        boolean hasEffectiveTestKey = (nextTestKeyEnc != null && !nextTestKeyEnc.isBlank()) || isTestStripeKey(stripeApiKey);
        boolean hasEffectiveLiveKey = (nextLiveKeyEnc != null && !nextLiveKeyEnc.isBlank()) || isLiveStripeKey(stripeApiKey);
        if ("STRIPE_TEST".equals(requestedMode) && !hasEffectiveTestKey) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "STRIPE_KEY_REQUIRED",
                    "Provide a Stripe Test secret key (sk_test_... or rk_test_...) before activating STRIPE_TEST mode");
        }
        if ("STRIPE_LIVE".equals(requestedMode) && !hasEffectiveLiveKey) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "STRIPE_KEY_REQUIRED",
                    "Provide a Stripe Live secret key (sk_live_... or rk_live_...) before activating STRIPE_LIVE mode");
        }

        UUID configId = existing != null ? existing.configId() : UUID.randomUUID();
        jdbc.update("""
                INSERT INTO reporting.billing_gateway_config (
                    config_id, tenant_id, environment_id, stripe_mode,
                    test_api_key_enc, test_api_key_hint, test_webhook_secret_enc, test_webhook_secret_hint,
                    live_api_key_enc, live_api_key_hint, live_webhook_secret_enc, live_webhook_secret_hint,
                    public_base_url, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id, environment_id) DO UPDATE SET
                    stripe_mode = EXCLUDED.stripe_mode,
                    test_api_key_enc = EXCLUDED.test_api_key_enc,
                    test_api_key_hint = EXCLUDED.test_api_key_hint,
                    test_webhook_secret_enc = EXCLUDED.test_webhook_secret_enc,
                    test_webhook_secret_hint = EXCLUDED.test_webhook_secret_hint,
                    live_api_key_enc = EXCLUDED.live_api_key_enc,
                    live_api_key_hint = EXCLUDED.live_api_key_hint,
                    live_webhook_secret_enc = EXCLUDED.live_webhook_secret_enc,
                    live_webhook_secret_hint = EXCLUDED.live_webhook_secret_hint,
                    public_base_url = EXCLUDED.public_base_url,
                    updated_at = now()
                """,
                configId, req.tenantId(), req.environmentId(), requestedMode,
                nextTestKeyEnc, nextTestKeyHint, nextTestWhEnc, nextTestWhHint,
                nextLiveKeyEnc, nextLiveKeyHint, nextLiveWhEnc, nextLiveWhHint,
                nextBaseUrl);

        GatewayConfigDto updated = getGatewayConfig(req.tenantId(), req.environmentId());
        reportingRepository.insertOutbox(
                req.tenantId(), req.environmentId(), "reporting.billing_gateway.updated",
                "BillingGatewayConfig", configId.toString(),
                UUID.randomUUID(), CanonicalJson.toJson(updated)
        );
        return updated;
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
                resolvePlan("SKU-ASSESS").monthlyOrBaseUsd(),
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
                : resolvePlan(sku).monthlyOrBaseUsd();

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

        ResolvedGateway gw = resolveGateway(tenantId, environmentId);
        String activeKey = "STRIPE_LIVE".equals(gw.stripeMode())
                ? gw.liveApiKey()
                : ("STRIPE_TEST".equals(gw.stripeMode()) ? gw.testApiKey() : "");

        String sessionId;
        String checkoutUrl;
        if (("STRIPE_TEST".equals(gw.stripeMode()) || "STRIPE_LIVE".equals(gw.stripeMode())) && !activeKey.isBlank()) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("mode", "payment");
            form.add("success_url", gw.publicBaseUrl() + "/settings/billing?paidInvoice=" + inv.invoiceId());
            form.add("cancel_url", gw.publicBaseUrl() + "/settings/billing?canceledInvoice=" + inv.invoiceId());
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
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + activeKey)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .body(form)
                        .retrieve()
                        .body(String.class);
                JsonNode root = MAPPER.readTree(body);
                String fallbackPrefix = "STRIPE_LIVE".equals(gw.stripeMode()) ? "cs_live_" : "cs_test_";
                sessionId = root.path("id").asText(fallbackPrefix + UUID.randomUUID().toString().substring(0, 8));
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
        JsonNode event;
        try {
            event = MAPPER.readTree(rawPayload);
        } catch (Exception ex) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_JSON", "Malformed JSON webhook body");
        }

        String eventType = event.path("type").asText("");
        boolean livemode = event.path("livemode").asBoolean(false);
        JsonNode dataObj = event.path("data").path("object");
        String invoiceIdStr = dataObj.path("metadata").path("invoiceId").asText(
                dataObj.path("client_reference_id").asText(""));
        String sessionId = dataObj.path("id").asText("");
        String paymentIntent = dataObj.path("payment_intent").asText("pi_stripe_" + UUID.randomUUID().toString().substring(0, 8));

        InvoiceDto target = lookupInvoiceForWebhook(invoiceIdStr, sessionId);
        List<String> candidateSecrets = collectWebhookSecrets(
                target != null ? target.tenantId() : null,
                target != null ? target.environmentId() : null,
                livemode
        );
        if (candidateSecrets.isEmpty()) {
            throw new ReportingDomainException(HttpStatus.UNAUTHORIZED, "STRIPE_WEBHOOK_SECRET_NOT_CONFIGURED",
                    "Stripe webhook endpoint requires a webhook secret in Settings UI or uacrf.billing.stripe.webhook-secret");
        }

        verifyAnyStripeSignature(rawPayload, stripeSignatureHeader, candidateSecrets);

        if (!("checkout.session.completed".equals(eventType) || "invoice.paid".equals(eventType))) {
            return Map.of("accepted", true, "eventType", eventType, "settled", false);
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

    private StoredGatewayRow findGatewayRow(UUID tenantId, UUID environmentId) {
        if (tenantId == null || environmentId == null) {
            return null;
        }
        List<StoredGatewayRow> rows = jdbc.query("""
                SELECT config_id, tenant_id, environment_id, stripe_mode,
                       test_api_key_enc, test_api_key_hint, test_webhook_secret_enc, test_webhook_secret_hint,
                       live_api_key_enc, live_api_key_hint, live_webhook_secret_enc, live_webhook_secret_hint,
                       public_base_url, updated_at
                FROM reporting.billing_gateway_config
                WHERE tenant_id = ? AND environment_id = ?
                """,
                (rs, rowNum) -> new StoredGatewayRow(
                        rs.getObject("config_id", UUID.class),
                        rs.getObject("tenant_id", UUID.class),
                        rs.getObject("environment_id", UUID.class),
                        rs.getString("stripe_mode"),
                        rs.getString("test_api_key_enc"),
                        rs.getString("test_api_key_hint"),
                        rs.getString("test_webhook_secret_enc"),
                        rs.getString("test_webhook_secret_hint"),
                        rs.getString("live_api_key_enc"),
                        rs.getString("live_api_key_hint"),
                        rs.getString("live_webhook_secret_enc"),
                        rs.getString("live_webhook_secret_hint"),
                        rs.getString("public_base_url"),
                        rs.getTimestamp("updated_at").toInstant()
                ),
                tenantId, environmentId);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private ResolvedGateway resolveGateway(UUID tenantId, UUID environmentId) {
        StoredGatewayRow row = findGatewayRow(tenantId, environmentId);
        String envTestKey = isTestStripeKey(stripeApiKey) ? stripeApiKey : "";
        String envLiveKey = isLiveStripeKey(stripeApiKey) ? stripeApiKey : "";
        String envWebhook = !stripeWebhookSecret.isBlank() ? stripeWebhookSecret : "";

        if (row == null) {
            String mode = stripeLiveEnabled && !stripeApiKey.isBlank()
                    ? (!envLiveKey.isBlank() ? "STRIPE_LIVE" : "STRIPE_TEST")
                    : "SANDBOX_SIMULATION";
            String source = !stripeApiKey.isBlank() || !envWebhook.isBlank() ? "ENVIRONMENT" : "SANDBOX_DEFAULT";
            return new ResolvedGateway(
                    mode,
                    envTestKey,
                    !envTestKey.isBlank() ? maskSecret(envTestKey, 8) : null,
                    "STRIPE_TEST".equals(mode) ? envWebhook : "",
                    "STRIPE_TEST".equals(mode) && !envWebhook.isBlank() ? maskSecret(envWebhook, 6) : null,
                    envLiveKey,
                    !envLiveKey.isBlank() ? maskSecret(envLiveKey, 8) : null,
                    "STRIPE_LIVE".equals(mode) ? envWebhook : (!"STRIPE_TEST".equals(mode) ? envWebhook : ""),
                    (!"STRIPE_TEST".equals(mode) && !envWebhook.isBlank()) ? maskSecret(envWebhook, 6) : null,
                    publicBaseUrl,
                    source,
                    null
            );
        }

        String testKey = decryptSecret(row.testApiKeyEnc());
        String testHint = row.testApiKeyHint();
        if (testKey.isBlank() && !envTestKey.isBlank()) {
            testKey = envTestKey;
            testHint = maskSecret(envTestKey, 8);
        }

        String testWh = decryptSecret(row.testWebhookSecretEnc());
        String testWhHint = row.testWebhookSecretHint();
        if (testWh.isBlank() && !envWebhook.isBlank() && !"STRIPE_LIVE".equals(row.stripeMode())) {
            testWh = envWebhook;
            testWhHint = maskSecret(envWebhook, 6);
        }

        String liveKey = decryptSecret(row.liveApiKeyEnc());
        String liveHint = row.liveApiKeyHint();
        if (liveKey.isBlank() && !envLiveKey.isBlank()) {
            liveKey = envLiveKey;
            liveHint = maskSecret(envLiveKey, 8);
        }

        String liveWh = decryptSecret(row.liveWebhookSecretEnc());
        String liveWhHint = row.liveWebhookSecretHint();
        if (liveWh.isBlank() && !envWebhook.isBlank() && "STRIPE_LIVE".equals(row.stripeMode())) {
            liveWh = envWebhook;
            liveWhHint = maskSecret(envWebhook, 6);
        }

        return new ResolvedGateway(
                row.stripeMode(),
                testKey, testHint,
                testWh, testWhHint,
                liveKey, liveHint,
                liveWh, liveWhHint,
                normalizeBaseUrl(row.publicBaseUrl(), this.publicBaseUrl),
                "DATABASE_SETTINGS",
                row.updatedAt()
        );
    }

    private static GatewayConfigDto toGatewayConfigDto(UUID tenantId, UUID environmentId, ResolvedGateway g) {
        return new GatewayConfigDto(
                tenantId,
                environmentId,
                g.stripeMode(),
                !g.testApiKey().isBlank(),
                g.testApiKeyHint(),
                !g.testWebhookSecret().isBlank(),
                g.testWebhookSecretHint(),
                !g.liveApiKey().isBlank(),
                g.liveApiKeyHint(),
                !g.liveWebhookSecret().isBlank(),
                g.liveWebhookSecretHint(),
                g.publicBaseUrl(),
                g.configSource(),
                g.updatedAt()
        );
    }

    private InvoiceDto lookupInvoiceForWebhook(String invoiceIdStr, String sessionId) {
        if (invoiceIdStr != null && !invoiceIdStr.isBlank()) {
            try {
                UUID iid = UUID.fromString(invoiceIdStr.trim());
                var match = jdbc.query("SELECT * FROM reporting.billing_invoice WHERE invoice_id = ?", INVOICE_MAPPER, iid);
                if (!match.isEmpty()) {
                    return match.getFirst();
                }
            } catch (IllegalArgumentException ignored) {
                // Fall back to stripe_session_id lookup below
            }
        }
        if (sessionId != null && !sessionId.isBlank()) {
            var match = jdbc.query("SELECT * FROM reporting.billing_invoice WHERE stripe_session_id = ?", INVOICE_MAPPER, sessionId);
            if (!match.isEmpty()) {
                return match.getFirst();
            }
        }
        return null;
    }

    private List<String> collectWebhookSecrets(UUID tenantId, UUID environmentId, boolean livemode) {
        Set<String> candidates = new LinkedHashSet<>();
        if (tenantId != null && environmentId != null) {
            StoredGatewayRow row = findGatewayRow(tenantId, environmentId);
            if (row != null) {
                String primary = decryptSecret(livemode ? row.liveWebhookSecretEnc() : row.testWebhookSecretEnc());
                String secondary = decryptSecret(livemode ? row.testWebhookSecretEnc() : row.liveWebhookSecretEnc());
                if (!primary.isBlank()) {
                    candidates.add(primary);
                }
                if (!secondary.isBlank()) {
                    candidates.add(secondary);
                }
            }
        } else {
            List<Map<String, Object>> allRows = jdbc.queryForList("""
                    SELECT test_webhook_secret_enc, live_webhook_secret_enc
                    FROM reporting.billing_gateway_config
                    ORDER BY updated_at DESC
                    """);
            for (Map<String, Object> r : allRows) {
                String firstEnc = (String) r.get(livemode ? "live_webhook_secret_enc" : "test_webhook_secret_enc");
                String secondEnc = (String) r.get(livemode ? "test_webhook_secret_enc" : "live_webhook_secret_enc");
                String first = decryptSecret(firstEnc);
                String second = decryptSecret(secondEnc);
                if (!first.isBlank()) {
                    candidates.add(first);
                }
                if (!second.isBlank()) {
                    candidates.add(second);
                }
            }
        }
        if (!stripeWebhookSecret.isBlank()) {
            candidates.add(stripeWebhookSecret);
        }
        return new ArrayList<>(candidates);
    }

    private static void verifyAnyStripeSignature(String rawPayload, String sigHeader, List<String> secrets) {
        ReportingDomainException lastFailure = null;
        for (String secret : secrets) {
            try {
                verifyStripeSignature(rawPayload, sigHeader, secret);
                return;
            } catch (ReportingDomainException ex) {
                lastFailure = ex;
            }
        }
        if (lastFailure != null) {
            throw lastFailure;
        }
        throw new ReportingDomainException(HttpStatus.UNAUTHORIZED, "INVALID_STRIPE_SIGNATURE",
                "Stripe signature verification failed");
    }

    private String encryptSecret(String plaintext) {
        try {
            byte[] iv = new byte[12];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, configAesKey, new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            return "v1:" + Base64.getEncoder().encodeToString(iv) + ":" + Base64.getEncoder().encodeToString(ct);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed encrypting billing credential", ex);
        }
    }

    private String decryptSecret(String stored) {
        if (stored == null || stored.isBlank()) {
            return "";
        }
        try {
            String[] parts = stored.split(":", 3);
            if (parts.length != 3 || !"v1".equals(parts[0])) {
                return "";
            }
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] ct = Base64.getDecoder().decode(parts[2]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, configAesKey, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "";
        }
    }

    private static SecretKeySpec deriveAesKey(String rawKey) {
        try {
            String effective = rawKey != null && !rawKey.isBlank()
                    ? rawKey.trim()
                    : "uacrf-dev-billing-seal-key-rotate-in-prod";
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(effective.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(digest, "AES");
        } catch (Exception ex) {
            throw new IllegalStateException("Failed deriving billing AES key", ex);
        }
    }

    private static String maskSecret(String secret, int prefixLen) {
        if (secret == null || secret.isBlank()) {
            return null;
        }
        String s = secret.trim();
        int safePrefix = Math.min(prefixLen, Math.max(4, s.length() / 3));
        if (s.length() <= safePrefix + 4) {
            return s.substring(0, Math.min(4, s.length())) + "••••";
        }
        return s.substring(0, safePrefix) + "••••" + s.substring(s.length() - 4);
    }

    private static String normalizeBaseUrl(String rawUrl, String fallback) {
        String candidate = rawUrl != null ? rawUrl.trim() : "";
        if (candidate.isBlank()) {
            candidate = fallback;
        }
        if (!(candidate.startsWith("http://") || candidate.startsWith("https://"))) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_PUBLIC_BASE_URL",
                    "Callback Base URL must start with http:// or https://");
        }
        while (candidate.endsWith("/")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        return candidate;
    }

    private static boolean isTestStripeKey(String key) {
        return key != null && (key.startsWith("sk_test_") || key.startsWith("rk_test_"));
    }

    private static boolean isLiveStripeKey(String key) {
        return key != null && (key.startsWith("sk_live_") || key.startsWith("rk_live_"));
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

    public record GatewayConfigDto(
            UUID tenantId,
            UUID environmentId,
            String stripeMode,
            boolean testKeyConfigured,
            String testApiKeyHint,
            boolean testWebhookSecretConfigured,
            String testWebhookSecretHint,
            boolean liveKeyConfigured,
            String liveApiKeyHint,
            boolean liveWebhookSecretConfigured,
            String liveWebhookSecretHint,
            String publicBaseUrl,
            String configSource,
            Instant updatedAt
    ) {
    }

    public record UpdateGatewayConfigRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String stripeMode,
            String testApiKey,
            String testWebhookSecret,
            String liveApiKey,
            String liveWebhookSecret,
            String publicBaseUrl,
            boolean clearTestSecrets,
            boolean clearLiveSecrets
    ) {
    }

    private record StoredGatewayRow(
            UUID configId,
            UUID tenantId,
            UUID environmentId,
            String stripeMode,
            String testApiKeyEnc,
            String testApiKeyHint,
            String testWebhookSecretEnc,
            String testWebhookSecretHint,
            String liveApiKeyEnc,
            String liveApiKeyHint,
            String liveWebhookSecretEnc,
            String liveWebhookSecretHint,
            String publicBaseUrl,
            Instant updatedAt
    ) {
    }

    private record ResolvedGateway(
            String stripeMode,
            String testApiKey,
            String testApiKeyHint,
            String testWebhookSecret,
            String testWebhookSecretHint,
            String liveApiKey,
            String liveApiKeyHint,
            String liveWebhookSecret,
            String liveWebhookSecretHint,
            String publicBaseUrl,
            String configSource,
            Instant updatedAt
    ) {
    }
}
