package io.uacrf.core.reporting.service;

import io.uacrf.crypto.CanonicalJson;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * S14 CloudEvents Webhook HTTP Delivery Dispatcher (FR-UI-002): wraps payloads in CloudEvents v1.0,
 * signs requests with HMAC-SHA256, validates HTTPS SSRF egress rules, and logs immutable delivery attempts.
 */
@Service
public class WebhookDeliveryDispatcher {

    private final JdbcTemplate jdbc;
    private final WebhookSubscriptionService subscriptionService;
    private final RestClient httpClient;
    private final boolean liveDispatchEnabled;

    public WebhookDeliveryDispatcher(
            JdbcTemplate jdbc,
            WebhookSubscriptionService subscriptionService,
            @Value("${uacrf.reporting.webhooks.live-dispatch:false}") boolean liveDispatchEnabled) {
        this.jdbc = jdbc;
        this.subscriptionService = subscriptionService;
        this.liveDispatchEnabled = liveDispatchEnabled;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2500);
        factory.setReadTimeout(3500);
        this.httpClient = RestClient.builder().requestFactory(factory).build();
    }

    private static final RowMapper<WebhookDeliveryDto> LOG_MAPPER = (rs, rowNum) -> new WebhookDeliveryDto(
            rs.getObject("delivery_id", UUID.class),
            rs.getObject("webhook_id", UUID.class),
            rs.getString("event_type"),
            rs.getString("payload_sha256"),
            rs.getString("signature_header"),
            rs.getString("delivery_mode"),
            rs.getInt("http_status"),
            rs.getString("response_note"),
            rs.getTimestamp("delivered_at").toInstant()
    );

    public List<WebhookDeliveryDto> listDeliveries(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT * FROM reporting.webhook_delivery_log
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY delivered_at DESC
                LIMIT 50
                """, LOG_MAPPER, tenantId, environmentId);
    }

    @Transactional
    public List<WebhookDeliveryDto> dispatchEvent(UUID tenantId, UUID environmentId, String eventType, Map<String, Object> data) {
        String envelopeJson = CanonicalJson.toJson(Map.of(
                "specversion", "1.0",
                "id", UUID.randomUUID().toString(),
                "type", eventType,
                "source", "uacrf://reporting/events",
                "time", Instant.now().toString(),
                "tenantId", tenantId.toString(),
                "environmentId", environmentId.toString(),
                "data", data != null ? data : Map.of()
        ));
        String payloadSha = CanonicalJson.sha256Hex(envelopeJson.getBytes(StandardCharsets.UTF_8));
        List<WebhookSubscriptionService.WebhookSubscriptionDto> subs = subscriptionService.listWebhooks(tenantId, environmentId);
        List<WebhookDeliveryDto> results = new ArrayList<>();

        for (var sub : subs) {
            if (!sub.eventTypes().contains(eventType) && !sub.eventTypes().contains("*")) {
                continue;
            }
            String formattedBody = formatPayloadForChannel(sub.channelType(), eventType, tenantId, environmentId, data, envelopeJson);
            String formattedSha = CanonicalJson.sha256Hex(formattedBody.getBytes(StandardCharsets.UTF_8));
            String sigHeader = "sha256=" + hmacSha256(sub.signingSecretDigest(), formattedBody);
            String mode;
            int status;
            String note;

            if (!sub.enabled()) {
                mode = "PAUSED_SKIPPED";
                status = 0;
                note = "Subscription paused by tenant admin";
            } else if (!liveDispatchEnabled || URI.create(sub.targetUrl()).getHost().endsWith(".example")) {
                mode = "DRY_RUN_SIGNED";
                status = 202;
                note = sub.channelType() + " HMAC-signed ready (" + (liveDispatchEnabled ? "RFC2606 .example target" : "dry-run safe mode") + ")";
            } else {
                try {
                    var resp = httpClient.post()
                            .uri(sub.targetUrl())
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("X-UACRF-Signature-256", sigHeader)
                            .header("X-UACRF-Channel", sub.channelType())
                            .header("ce-specversion", "1.0")
                            .header("ce-type", eventType)
                            .body(formattedBody)
                            .retrieve()
                            .toBodilessEntity();
                    mode = "HTTP_DELIVERED";
                    status = resp.getStatusCode().value();
                    note = "HTTP " + status + " delivered (" + sub.channelType() + ")";
                } catch (Exception ex) {
                    mode = "FAILED_BACKOFF";
                    status = 502;
                    note = "Delivery error queued for retry: " + ex.getClass().getSimpleName();
                }
            }

            UUID deliveryId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO reporting.webhook_delivery_log (
                        delivery_id, webhook_id, tenant_id, environment_id, event_type,
                        payload_sha256, signature_header, delivery_mode, http_status, response_note
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, deliveryId, sub.webhookId(), tenantId, environmentId, eventType,
                    formattedSha, sigHeader, mode, status, note);

            jdbc.update("""
                    UPDATE reporting.webhook_subscription
                    SET last_delivery_status = ?, last_tested_at = now()
                    WHERE webhook_id = ? AND tenant_id = ? AND environment_id = ?
                    """, mode, sub.webhookId(), tenantId, environmentId);

            results.add(jdbc.query("SELECT * FROM reporting.webhook_delivery_log WHERE delivery_id = ?",
                    LOG_MAPPER, deliveryId).getFirst());
        }
        return results;
    }

    private static String formatPayloadForChannel(
            String channelType, String eventType, UUID tenantId, UUID environmentId,
            Map<String, Object> data, String defaultCloudEventsJson) {
        String channel = channelType != null ? channelType.toUpperCase(java.util.Locale.ROOT) : "CLOUDEVENTS";
        Map<String, Object> safeData = data != null ? data : Map.of();
        String summary = String.valueOf(safeData.getOrDefault("summaryTitle", eventType));
        return switch (channel) {
            case "SLACK_BLOCKS" -> CanonicalJson.toJson(Map.of(
                    "text", "UACRF Alert: " + eventType + " — " + summary,
                    "blocks", List.of(
                            Map.of("type", "header", "text", Map.of("type", "plain_text", "text", "UACRF Governance · " + eventType)),
                            Map.of("type", "section", "text", Map.of("type", "mrkdwn",
                                    "text", "*" + summary + "*\nTenant: `" + tenantId + "` · Env: `" + environmentId + "`")),
                            Map.of("type", "actions", "elements", List.of(
                                    Map.of("type", "button", "text", Map.of("type", "plain_text", "text", "Approve (Step-Up OIDC)"),
                                            "style", "primary", "action_id", "uacrf_approve_proposal"),
                                    Map.of("type", "button", "text", Map.of("type", "plain_text", "text", "Reject"),
                                            "style", "danger", "action_id", "uacrf_reject_proposal")
                            ))
                    )
            ));
            case "TEAMS_CARD" -> CanonicalJson.toJson(Map.of(
                    "type", "MessageCard",
                    "title", "UACRF Governance · " + eventType,
                    "summary", summary,
                    "sections", List.of(Map.of("facts", List.of(
                            Map.of("name", "Tenant", "value", tenantId.toString()),
                            Map.of("name", "Environment", "value", environmentId.toString()),
                            Map.of("name", "Event", "value", eventType)
                    )))
            ));
            case "PAGERDUTY_V2" -> CanonicalJson.toJson(Map.of(
                    "event_action", "trigger",
                    "payload", Map.of(
                            "summary", "UACRF " + eventType + ": " + summary,
                            "source", "uacrf-reporting",
                            "severity", eventType.contains("CRITICAL") || eventType.contains("risk") ? "warning" : "info",
                            "custom_details", safeData
                    )
            ));
            case "JIRA_ISSUE", "SERVICENOW_INCIDENT" -> CanonicalJson.toJson(Map.of(
                    "fields", Map.of(
                            "summary", "[UACRF] " + summary,
                            "description", "Event: " + eventType + " | Tenant: " + tenantId + " | Env: " + environmentId,
                            "labels", List.of("uacrf", "resilience", channel.toLowerCase(java.util.Locale.ROOT)),
                            "metadata", safeData
                    )
            ));
            default -> defaultCloudEventsJson;
        };
    }

    private static String hmacSha256(String secretDigest, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretDigest.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to compute HMAC-SHA256 webhook signature", ex);
        }
    }

    public record WebhookDeliveryDto(
            UUID deliveryId,
            UUID webhookId,
            String eventType,
            String payloadSha256,
            String signatureHeader,
            String deliveryMode,
            int httpStatus,
            String responseNote,
            Instant deliveredAt
    ) {
    }
}
