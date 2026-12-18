package io.uacrf.core.reporting.service;

import io.uacrf.core.reporting.api.ReportingDomainException;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * S14 Ecosystem Integrations: manages PagerDuty / Opsgenie On-Call & Change Freeze state
 * and triggers formatted ChatOps (Slack/Teams) approval cards & Jira/ServiceNow ticket syncs.
 */
@Service
public class EcosystemIntegrationService {

    private static final Set<String> VALID_ONCALL_PROVIDERS = Set.of("PAGERDUTY", "OPSGENIE", "INCIDENT_IO", "MANUAL");

    private final JdbcTemplate jdbc;
    private final WebhookDeliveryDispatcher dispatcher;

    public EcosystemIntegrationService(JdbcTemplate jdbc, WebhookDeliveryDispatcher dispatcher) {
        this.jdbc = jdbc;
        this.dispatcher = dispatcher;
    }

    private static final RowMapper<OncallFreezeDto> FREEZE_MAPPER = (rs, rowNum) -> new OncallFreezeDto(
            rs.getObject("state_id", UUID.class),
            rs.getObject("tenant_id", UUID.class),
            rs.getObject("environment_id", UUID.class),
            rs.getString("provider"),
            rs.getBoolean("freeze_active"),
            rs.getString("active_incident_ref"),
            rs.getString("oncall_primary_email"),
            rs.getString("reason"),
            rs.getTimestamp("updated_at").toInstant()
    );

    public OncallFreezeDto getOncallFreeze(UUID tenantId, UUID environmentId) {
        List<OncallFreezeDto> rows = jdbc.query("""
                SELECT * FROM reporting.oncall_freeze_state
                WHERE tenant_id = ? AND environment_id = ?
                """, FREEZE_MAPPER, tenantId, environmentId);
        if (!rows.isEmpty()) {
            return rows.getFirst();
        }
        return new OncallFreezeDto(
                null, tenantId, environmentId, "PAGERDUTY", false, null,
                "sre-primary@customer.example", "No active incident or change freeze", Instant.now()
        );
    }

    @Transactional
    public OncallFreezeDto updateOncallFreeze(UpdateOncallFreezeRequest req) {
        String provider = req.provider() != null ? req.provider().trim().toUpperCase(Locale.ROOT) : "PAGERDUTY";
        if (!VALID_ONCALL_PROVIDERS.contains(provider)) {
            throw new ReportingDomainException(HttpStatus.BAD_REQUEST, "INVALID_ONCALL_PROVIDER",
                    "Unsupported on-call provider: " + provider);
        }
        UUID id = UUID.randomUUID();
        String oncall = req.oncallPrimaryEmail() != null && !req.oncallPrimaryEmail().isBlank()
                ? req.oncallPrimaryEmail().trim() : "sre-primary@customer.example";
        String reason = req.reason() != null && !req.reason().isBlank()
                ? req.reason().trim() : (req.freezeActive() ? "Active incident freeze enabled" : "Change freeze cleared");
        String incRef = req.activeIncidentRef() != null && !req.activeIncidentRef().isBlank()
                ? req.activeIncidentRef().trim() : null;

        jdbc.update("""
                INSERT INTO reporting.oncall_freeze_state (
                    state_id, tenant_id, environment_id, provider, freeze_active, active_incident_ref, oncall_primary_email, reason, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id, environment_id) DO UPDATE SET
                    provider = EXCLUDED.provider,
                    freeze_active = EXCLUDED.freeze_active,
                    active_incident_ref = EXCLUDED.active_incident_ref,
                    oncall_primary_email = EXCLUDED.oncall_primary_email,
                    reason = EXCLUDED.reason,
                    updated_at = now()
                """, id, req.tenantId(), req.environmentId(), provider, req.freezeActive(), incRef, oncall, reason);

        return getOncallFreeze(req.tenantId(), req.environmentId());
    }

    @Transactional
    public Map<String, Object> dispatchChatOpsOrTicketAction(
            UUID tenantId, UUID environmentId, String actionKind, String summaryTitle, String referenceId) {
        String eventType = switch (actionKind.trim().toUpperCase(Locale.ROOT)) {
            case "JIRA_TICKET" -> "uacrf.learning.ticket_sync";
            case "PAGERDUTY_ALERT" -> "uacrf.risk.state_changed";
            default -> "uacrf.recovery.approval_requested";
        };
        var deliveries = dispatcher.dispatchEvent(tenantId, environmentId, eventType, Map.of(
                "actionKind", actionKind,
                "summaryTitle", summaryTitle,
                "referenceId", referenceId != null ? referenceId : UUID.randomUUID().toString()
        ));
        return Map.of(
                "actionKind", actionKind,
                "eventType", eventType,
                "deliveriesDispatched", deliveries.size(),
                "deliveries", deliveries
        );
    }

    public record OncallFreezeDto(
            UUID stateId,
            UUID tenantId,
            UUID environmentId,
            String provider,
            boolean freezeActive,
            String activeIncidentRef,
            String oncallPrimaryEmail,
            String reason,
            Instant updatedAt
    ) {
    }

    public record UpdateOncallFreezeRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String provider,
            boolean freezeActive,
            String activeIncidentRef,
            String oncallPrimaryEmail,
            String reason
    ) {
    }
}
