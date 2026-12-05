package io.uacrf.discovery.service;

import io.uacrf.discovery.api.DiscoveryDtos.ConnectionDto;
import io.uacrf.discovery.api.DiscoveryDtos.DiscoveredEdgeDto;
import io.uacrf.discovery.api.DiscoveryDtos.ObservationDto;
import io.uacrf.discovery.api.DiscoveryDtos.TelemetryStreamPolicyDto;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class DiscoveryRepository {

    private final JdbcTemplate jdbc;

    public DiscoveryRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ConnectionDto> listConnections(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT connection_id, tenant_id, environment_id, connection_name, provider, status,
                       access_level, telemetry_source, affected_source, impact_note, recovery_access, last_collected_at,
                       external_account_id, compartment_or_scope, role_arn_or_profile, external_id, regions, continuous_enabled
                FROM discovery.connector_connection
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY created_at, connection_name
                """, this::mapConnection, tenantId, environmentId);
    }

    public Optional<ConnectionDto> findConnection(UUID tenantId, UUID environmentId, UUID connectionId) {
        List<ConnectionDto> rows = jdbc.query("""
                SELECT connection_id, tenant_id, environment_id, connection_name, provider, status,
                       access_level, telemetry_source, affected_source, impact_note, recovery_access, last_collected_at,
                       external_account_id, compartment_or_scope, role_arn_or_profile, external_id, regions, continuous_enabled
                FROM discovery.connector_connection
                WHERE tenant_id = ? AND environment_id = ? AND connection_id = ?
                """, this::mapConnection, tenantId, environmentId, connectionId);
        return rows.stream().findFirst();
    }

    public ConnectionDto insertConnection(ConnectionDto dto) {
        jdbc.update("""
                INSERT INTO discovery.connector_connection (
                    connection_id, tenant_id, environment_id, connection_name, provider, status,
                    access_level, telemetry_source, affected_source, impact_note, recovery_access, last_collected_at,
                    external_account_id, compartment_or_scope, role_arn_or_profile, external_id, regions, continuous_enabled
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                dto.connectionId(), dto.tenantId(), dto.environmentId(), dto.connectionName(),
                dto.provider(), dto.status(), dto.accessLevel(), dto.telemetrySource(),
                dto.affectedSource(), dto.impactNote(), dto.recoveryAccess(),
                dto.lastCollectedAt() != null ? Timestamp.from(dto.lastCollectedAt()) : null,
                dto.externalAccountId(), dto.compartmentOrScope(), dto.roleArnOrProfile(),
                dto.externalId(), dto.regions() != null ? dto.regions() : "", dto.continuousEnabled());
        return dto;
    }

    public void updateConnectionCollection(UUID tenantId, UUID environmentId, String provider, Instant collectedAt) {
        jdbc.update("""
                UPDATE discovery.connector_connection
                SET last_collected_at = ?, status = CASE WHEN status = 'NOT_CONFIGURED' THEN 'CONNECTED' ELSE status END
                WHERE tenant_id = ? AND environment_id = ? AND provider = ?
                """, Timestamp.from(collectedAt), tenantId, environmentId, provider);
    }

    public void updateConnectionCollectionById(UUID tenantId, UUID environmentId, UUID connectionId, Instant collectedAt) {
        jdbc.update("""
                UPDATE discovery.connector_connection
                SET last_collected_at = ?, status = CASE WHEN status = 'NOT_CONFIGURED' THEN 'CONNECTED' ELSE status END
                WHERE tenant_id = ? AND environment_id = ? AND connection_id = ?
                """, Timestamp.from(collectedAt), tenantId, environmentId, connectionId);
    }

    public void updateConnectionVerification(UUID tenantId, UUID environmentId, UUID connectionId, String nextStatus, String impactNote, Instant checkedAt) {
        jdbc.update("""
                UPDATE discovery.connector_connection
                SET status = ?, impact_note = ?, last_collected_at = ?
                WHERE tenant_id = ? AND environment_id = ? AND connection_id = ?
                """, nextStatus, impactNote, Timestamp.from(checkedAt), tenantId, environmentId, connectionId);
    }

    public void insertObservation(ObservationDto o, String payloadJson) {
        jdbc.update("""
                INSERT INTO discovery.telemetry_observation (
                    observation_id, tenant_id, environment_id, service_id, subject_canonical_id,
                    provider, signal_type, metric_name, metric_value, unit, threshold_value, severity,
                    telemetry_source, raw_digest, raw_reference, payload_json, occurred_at, ingested_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """,
                o.observationId(), o.tenantId(), o.environmentId(), o.serviceId(), o.subjectCanonicalId(),
                o.provider(), o.signalType(), o.metricName(), o.metricValue(), o.unit(), o.thresholdValue(),
                o.severity(), o.telemetrySource(), o.rawDigest(), o.rawReference(), payloadJson,
                Timestamp.from(o.occurredAt()), Timestamp.from(o.ingestedAt()));
    }

    public List<ObservationDto> listObservations(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT observation_id, tenant_id, environment_id, service_id, subject_canonical_id,
                       provider, signal_type, metric_name, metric_value, unit, threshold_value, severity,
                       telemetry_source, raw_digest, raw_reference, occurred_at, ingested_at
                FROM discovery.telemetry_observation
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY occurred_at DESC
                LIMIT 100
                """, this::mapObservation, tenantId, environmentId);
    }

    public void upsertDiscoveredEdge(DiscoveredEdgeDto e) {
        jdbc.update("""
                DELETE FROM discovery.discovered_edge
                WHERE tenant_id = ? AND environment_id = ?
                  AND source_canonical_id = ? AND relationship_type = ? AND target_canonical_id = ?
                """, e.tenantId(), e.environmentId(), e.sourceCanonicalId(), e.relationshipType(), e.targetCanonicalId());

        jdbc.update("""
                INSERT INTO discovery.discovered_edge (
                    edge_id, tenant_id, environment_id, source_canonical_id, source_label, source_display,
                    relationship_type, target_canonical_id, target_label, target_display, importance,
                    edge_state, observation_source, owner_confirmed, telemetry_source, last_observed_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                e.edgeId(), e.tenantId(), e.environmentId(), e.sourceCanonicalId(), e.sourceLabel(),
                e.sourceDisplay(), e.relationshipType(), e.targetCanonicalId(), e.targetLabel(),
                e.targetDisplay(), e.importance(), e.edgeState(), e.observationSource(),
                e.ownerConfirmed(), e.telemetrySource(), Timestamp.from(e.lastObservedAt()));
    }

    public List<DiscoveredEdgeDto> listDiscoveredEdges(UUID tenantId, UUID environmentId) {
        return jdbc.query("""
                SELECT edge_id, tenant_id, environment_id, source_canonical_id, source_label, source_display,
                       relationship_type, target_canonical_id, target_label, target_display, importance,
                       edge_state, observation_source, owner_confirmed, telemetry_source, last_observed_at
                FROM discovery.discovered_edge
                WHERE tenant_id = ? AND environment_id = ?
                ORDER BY source_display, target_display
                """, this::mapEdge, tenantId, environmentId);
    }

    public void insertOutbox(UUID tenantId, UUID environmentId, String eventType, String aggregateType,
                             String aggregateId, UUID correlationId, String payloadJson) {
        jdbc.update("""
                INSERT INTO integration.outbox_event (
                    outbox_id, tenant_id, environment_id, event_type, aggregate_type, aggregate_id, correlation_id, payload_json
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb)
                """, UUID.randomUUID(), tenantId, environmentId, eventType, aggregateType, aggregateId, correlationId, payloadJson);
    }

    public TelemetryStreamPolicyDto getOrCreateStreamPolicy(UUID tenantId, UUID environmentId, boolean defaultContinuous) {
        String defaultMode = defaultContinuous ? "CONTINUOUS_STREAM" : "ON_DEMAND_ONLY";
        jdbc.update("""
                INSERT INTO discovery.telemetry_stream_policy (
                    tenant_id, environment_id, stream_mode, continuous_enabled, otel_ingest_enabled,
                    poll_interval_seconds, enabled_providers, reason, updated_by, last_stream_status
                ) VALUES (?, ?, ?, ?, ?, 60, 'GCP,AWS,AZURE,OCI', 'Auto-initialized telemetry policy', 'System', 'IDLE')
                ON CONFLICT (tenant_id, environment_id) DO NOTHING
                """, tenantId, environmentId, defaultMode, defaultContinuous, defaultContinuous);
        return jdbc.queryForObject("""
                SELECT tenant_id, environment_id, stream_mode, continuous_enabled, otel_ingest_enabled,
                       poll_interval_seconds, enabled_providers, reason, updated_by,
                       last_stream_run_at, last_stream_status, last_stream_summary, updated_at
                FROM discovery.telemetry_stream_policy
                WHERE tenant_id = ? AND environment_id = ?
                """, this::mapStreamPolicy, tenantId, environmentId);
    }

    public TelemetryStreamPolicyDto upsertStreamPolicy(
            UUID tenantId, UUID environmentId, boolean continuousEnabled, boolean otelIngestEnabled,
            int pollIntervalSeconds, String enabledProviders, String reason, String updatedBy) {
        String mode = continuousEnabled ? "CONTINUOUS_STREAM" : "ON_DEMAND_ONLY";
        jdbc.update("""
                INSERT INTO discovery.telemetry_stream_policy (
                    tenant_id, environment_id, stream_mode, continuous_enabled, otel_ingest_enabled,
                    poll_interval_seconds, enabled_providers, reason, updated_by, last_stream_status, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CASE WHEN ? THEN 'ACTIVE' ELSE 'IDLE' END, now())
                ON CONFLICT (tenant_id, environment_id) DO UPDATE SET
                    stream_mode = EXCLUDED.stream_mode,
                    continuous_enabled = EXCLUDED.continuous_enabled,
                    otel_ingest_enabled = EXCLUDED.otel_ingest_enabled,
                    poll_interval_seconds = EXCLUDED.poll_interval_seconds,
                    enabled_providers = EXCLUDED.enabled_providers,
                    reason = EXCLUDED.reason,
                    updated_by = EXCLUDED.updated_by,
                    last_stream_status = CASE WHEN EXCLUDED.continuous_enabled THEN 'ACTIVE' ELSE 'IDLE' END,
                    updated_at = now()
                """,
                tenantId, environmentId, mode, continuousEnabled, otelIngestEnabled,
                pollIntervalSeconds, enabledProviders, reason, updatedBy, continuousEnabled);
        return getOrCreateStreamPolicy(tenantId, environmentId, continuousEnabled);
    }

    public List<TelemetryStreamPolicyDto> listContinuousStreamPolicies() {
        return jdbc.query("""
                SELECT tenant_id, environment_id, stream_mode, continuous_enabled, otel_ingest_enabled,
                       poll_interval_seconds, enabled_providers, reason, updated_by,
                       last_stream_run_at, last_stream_status, last_stream_summary, updated_at
                FROM discovery.telemetry_stream_policy
                WHERE continuous_enabled = TRUE
                ORDER BY updated_at ASC
                """, this::mapStreamPolicy);
    }

    public void updateStreamRunStatus(UUID tenantId, UUID environmentId, Instant runAt, String status, String summary) {
        jdbc.update("""
                UPDATE discovery.telemetry_stream_policy
                SET last_stream_run_at = ?, last_stream_status = ?, last_stream_summary = ?, updated_at = now()
                WHERE tenant_id = ? AND environment_id = ?
                """, Timestamp.from(runAt), status, summary, tenantId, environmentId);
    }

    private TelemetryStreamPolicyDto mapStreamPolicy(ResultSet rs, int rowNum) throws SQLException {
        Timestamp runTs = rs.getTimestamp("last_stream_run_at");
        Timestamp updTs = rs.getTimestamp("updated_at");
        return new TelemetryStreamPolicyDto(
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("environment_id", UUID.class),
                rs.getString("stream_mode"),
                rs.getBoolean("continuous_enabled"),
                rs.getBoolean("otel_ingest_enabled"),
                rs.getInt("poll_interval_seconds"),
                rs.getString("enabled_providers"),
                rs.getString("reason"),
                rs.getString("updated_by"),
                runTs != null ? runTs.toInstant() : null,
                rs.getString("last_stream_status"),
                rs.getString("last_stream_summary"),
                updTs != null ? updTs.toInstant() : Instant.now()
        );
    }

    private ConnectionDto mapConnection(ResultSet rs, int rowNum) throws SQLException {
        Timestamp ts = rs.getTimestamp("last_collected_at");
        return new ConnectionDto(
                rs.getObject("connection_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("environment_id", UUID.class),
                rs.getString("connection_name"),
                rs.getString("provider"),
                rs.getString("status"),
                rs.getString("access_level"),
                rs.getString("telemetry_source"),
                rs.getString("affected_source"),
                rs.getString("impact_note"),
                rs.getString("recovery_access"),
                ts != null ? ts.toInstant() : null,
                rs.getString("external_account_id"),
                rs.getString("compartment_or_scope"),
                rs.getString("role_arn_or_profile"),
                rs.getString("external_id"),
                rs.getString("regions"),
                rs.getBoolean("continuous_enabled")
        );
    }

    private ObservationDto mapObservation(ResultSet rs, int rowNum) throws SQLException {
        return new ObservationDto(
                rs.getObject("observation_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("environment_id", UUID.class),
                rs.getObject("service_id", UUID.class),
                rs.getString("subject_canonical_id"),
                rs.getString("provider"),
                rs.getString("signal_type"),
                rs.getString("metric_name"),
                rs.getObject("metric_value") != null ? rs.getDouble("metric_value") : null,
                rs.getString("unit"),
                rs.getObject("threshold_value") != null ? rs.getDouble("threshold_value") : null,
                rs.getString("severity"),
                rs.getString("telemetry_source"),
                rs.getString("raw_digest"),
                rs.getString("raw_reference"),
                rs.getTimestamp("occurred_at").toInstant(),
                rs.getTimestamp("ingested_at").toInstant()
        );
    }

    private DiscoveredEdgeDto mapEdge(ResultSet rs, int rowNum) throws SQLException {
        return new DiscoveredEdgeDto(
                rs.getObject("edge_id", UUID.class),
                rs.getObject("tenant_id", UUID.class),
                rs.getObject("environment_id", UUID.class),
                rs.getString("source_canonical_id"),
                rs.getString("source_label"),
                rs.getString("source_display"),
                rs.getString("relationship_type"),
                rs.getString("target_canonical_id"),
                rs.getString("target_label"),
                rs.getString("target_display"),
                rs.getString("importance"),
                rs.getString("edge_state"),
                rs.getString("observation_source"),
                rs.getBoolean("owner_confirmed"),
                rs.getString("telemetry_source"),
                rs.getTimestamp("last_observed_at").toInstant()
        );
    }
}
