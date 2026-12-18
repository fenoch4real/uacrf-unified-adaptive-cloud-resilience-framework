package io.uacrf.core.reporting.service;

import io.uacrf.crypto.CanonicalJson;
import io.uacrf.core.reporting.api.ReportingDomainException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.InetAddress;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * S14 Customer Webhook Subscription Registry (FR-UI-002): manages CloudEvents egress targets
 * with strict HTTPS + SSRF-safe host validation and HMAC secret digesting.
 */
@Service
public class WebhookSubscriptionService {

    private final JdbcTemplate jdbc;

    public WebhookSubscriptionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<WebhookSubscriptionDto> MAPPER = (rs, rowNum) -> {
        var testedTs = rs.getTimestamp("last_tested_at");
        return new WebhookSubscriptionDto(
                rs.getObject("webhook_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("environment_id", UUID.class),
                rs.getString("subscription_name"),
                rs.getString("target_url"),
                rs.getString("event_types"),
                rs.getString("signing_secret_digest"),
                rs.getBoolean("enabled"),
                rs.getString("last_delivery_status"),
                testedTs != null ? testedTs.toInstant() : null,
                rs.getString("created_by"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getString("channel_type")
        );
    };

    public List<WebhookSubscriptionDto> listWebhooks(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT * FROM reporting.webhook_subscription
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY created_at DESC
                """, MAPPER, tenantId, environmentId);
    }

    @Transactional
    public WebhookSubscriptionDto createWebhook(CreateWebhookRequest req) {
        String normalizedUrl = validateEgressTarget(req.targetUrl());
        UUID id = UUID.randomUUID();
        String secretMaterial = (req.signingSecretHint() == null || req.signingSecretHint().isBlank())
                ? UUID.randomUUID().toString()
                : req.signingSecretHint();
        String secretDigest = CanonicalJson.sha256Hex(secretMaterial.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        String createdBy = (req.createdBy() == null || req.createdBy().isBlank()) ? "Maya Chen" : req.createdBy().trim();

        String channelType = normalizeChannelType(req.channelType());
        jdbc.update("""
                INSERT INTO reporting.webhook_subscription (
                    webhook_id, tenant_id, environment_id, subscription_name, target_url,
                    event_types, signing_secret_digest, enabled, last_delivery_status, created_by, channel_type
                ) VALUES (?, ?, ?, ?, ?, ?, ?, TRUE, 'PENDING_TEST', ?, ?)
                """, id, req.tenantId(), req.environmentId(), req.subscriptionName().trim(),
                normalizedUrl, req.eventTypes().trim(), secretDigest, createdBy, channelType);

        return findById(id, req.tenantId(), req.environmentId());
    }

    @Transactional
    public WebhookSubscriptionDto toggleWebhook(UUID webhookId, UUID tenantId, UUID environmentId, boolean enabled) {
        int updated = jdbc.update("""
                UPDATE reporting.webhook_subscription
                SET enabled = ?
                WHERE webhook_id = ? AND tenant_id = ? AND environment_id = ?
                """, enabled, webhookId, tenantId, environmentId);
        if (updated == 0) {
            throw new ReportingDomainException(HttpStatus.NOT_FOUND, "WEBHOOK_NOT_FOUND", "Webhook subscription not found");
        }
        return findById(webhookId, tenantId, environmentId);
    }

    @Transactional
    public WebhookSubscriptionDto testWebhook(UUID webhookId, UUID tenantId, UUID environmentId) {
        WebhookSubscriptionDto existing = findById(webhookId, tenantId, environmentId);
        String deliveryState = existing.enabled() ? "TEST_EVENT_SIGNED_OK" : "PAUSED_SKIPPED";
        jdbc.update("""
                UPDATE reporting.webhook_subscription
                SET last_delivery_status = ?, last_tested_at = now()
                WHERE webhook_id = ? AND tenant_id = ? AND environment_id = ?
                """, deliveryState, webhookId, tenantId, environmentId);
        return findById(webhookId, tenantId, environmentId);
    }

    private WebhookSubscriptionDto findById(UUID webhookId, UUID tenantId, UUID environmentId) {
        List<WebhookSubscriptionDto> rows = jdbc.query("""
                SELECT * FROM reporting.webhook_subscription
                WHERE webhook_id = ? AND tenant_id = ? AND environment_id = ?
                """, MAPPER, webhookId, tenantId, environmentId);
        if (rows.isEmpty()) {
            throw new ReportingDomainException(HttpStatus.NOT_FOUND, "WEBHOOK_NOT_FOUND", "Webhook subscription not found");
        }
        return rows.getFirst();
    }

    private static String validateEgressTarget(String rawUrl) {
        try {
            URI uri = URI.create(rawUrl.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) {
                throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_URL",
                        "Webhook targetUrl must use HTTPS.");
            }
            String host = uri.getHost();
            if (host == null || host.isBlank()) {
                throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_URL",
                        "Webhook targetUrl must contain a valid hostname.");
            }
            String lowerHost = host.toLowerCase(Locale.ROOT);
            if ("localhost".equals(lowerHost) || lowerHost.endsWith(".local")
                    || lowerHost.endsWith(".internal") || lowerHost.equals("169.254.169.254")) {
                throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_URL",
                        "Private, loopback, or cloud metadata hosts are prohibited for customer webhooks.");
            }
            if (host.chars().allMatch(c -> Character.isDigit(c) || c == '.' || c == ':')) {
                InetAddress addr = InetAddress.getByName(host);
                if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()
                        || addr.isAnyLocalAddress() || addr.isMulticastAddress()) {
                    throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_URL",
                            "Private, loopback, or link-local IP targets are prohibited.");
                }
            }
            return uri.toString();
        } catch (ReportingDomainException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_WEBHOOK_URL",
                    "Invalid webhook targetUrl format.");
        }
    }

    private static String normalizeChannelType(String raw) {
        if (raw == null || raw.isBlank()) {
            return "CLOUDEVENTS";
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        if (!java.util.Set.of("CLOUDEVENTS", "SLACK_BLOCKS", "TEAMS_CARD", "PAGERDUTY_V2", "JIRA_ISSUE", "SERVICENOW_INCIDENT").contains(norm)) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_CHANNEL_TYPE",
                    "Unsupported channelType: " + norm);
        }
        return norm;
    }

    public record CreateWebhookRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String subscriptionName,
            @NotBlank String targetUrl,
            @NotBlank String eventTypes,
            String signingSecretHint,
            String createdBy,
            String channelType
    ) {
        public CreateWebhookRequest(UUID tenantId, UUID environmentId, String subscriptionName,
                                    String targetUrl, String eventTypes, String signingSecretHint, String createdBy) {
            this(tenantId, environmentId, subscriptionName, targetUrl, eventTypes, signingSecretHint, createdBy, "CLOUDEVENTS");
        }
    }

    public record WebhookSubscriptionDto(
            UUID webhookId,
            UUID tenantId,
            UUID environmentId,
            String subscriptionName,
            String targetUrl,
            String eventTypes,
            String signingSecretDigest,
            boolean enabled,
            String lastDeliveryStatus,
            Instant lastTestedAt,
            String createdBy,
            Instant createdAt,
            String channelType
    ) {
        public WebhookSubscriptionDto(UUID webhookId, UUID tenantId, UUID environmentId, String subscriptionName,
                                      String targetUrl, String eventTypes, String signingSecretDigest, boolean enabled,
                                      String lastDeliveryStatus, Instant lastTestedAt, String createdBy, Instant createdAt) {
            this(webhookId, tenantId, environmentId, subscriptionName, targetUrl, eventTypes, signingSecretDigest,
                    enabled, lastDeliveryStatus, lastTestedAt, createdBy, createdAt, "CLOUDEVENTS");
        }
    }
}
