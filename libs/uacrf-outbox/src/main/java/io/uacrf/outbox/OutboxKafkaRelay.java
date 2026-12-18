package io.uacrf.outbox;

import io.uacrf.crypto.CanonicalJson;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

/**
 * Leased Transactional Outbox Relay publishing `*.outbox_event` rows into
 * Kafka/Redpanda topics using CloudEvents envelope formatting.
 */
public final class OutboxKafkaRelay {

    private static final Set<String> STANDARD_TABLES = Set.of(
            "integration.outbox_event",
            "evidence.outbox_event",
            "graph.outbox_event",
            "objectives.outbox_event",
            "assessment.outbox_event",
            "knowledge.outbox_event",
            "policy.outbox_event"
    );

    private static final Set<String> PUBLISHED_AT_ONLY_TABLES = Set.of(
            "reporting.outbox_event"
    );

    private static final Set<String> AGGREGATE_VERSION_TABLES = Set.of(
            "foundation.outbox_event",
            "catalog.outbox_event"
    );

    private OutboxKafkaRelay() {
    }

    public static int relayPendingBatch(JdbcTemplate jdbc, String bootstrapServers, String topic, int limit) {
        return relayPendingBatch(jdbc, "integration.outbox_event", bootstrapServers, topic, limit);
    }

    private static boolean isSupportedTable(String outboxTable) {
        return outboxTable != null && (STANDARD_TABLES.contains(outboxTable)
                || PUBLISHED_AT_ONLY_TABLES.contains(outboxTable)
                || AGGREGATE_VERSION_TABLES.contains(outboxTable));
    }

    public static int relayPendingBatch(JdbcTemplate jdbc, String outboxTable, String bootstrapServers, String topic, int limit) {
        if (!isSupportedTable(outboxTable)) {
            throw new IllegalArgumentException("Unsupported outbox table: " + outboxTable);
        }
        boolean legacySchema = AGGREGATE_VERSION_TABLES.contains(outboxTable);
        boolean publishedAtOnly = PUBLISHED_AT_ONLY_TABLES.contains(outboxTable);

        List<Map<String, Object>> rows;
        if (legacySchema) {
            rows = jdbc.queryForList("""
                    SELECT outbox_event_id AS outbox_id, tenant_id, tenant_id AS environment_id,
                           event_type, aggregate_type, aggregate_id::text AS aggregate_id,
                           outbox_event_id::text AS correlation_id, payload::text AS payload_json, occurred_at AS created_at
                    FROM %s
                    WHERE publish_status = 'pending'
                    ORDER BY occurred_at ASC
                    LIMIT ?
                    """.formatted(outboxTable), limit);
        } else if (publishedAtOnly) {
            rows = jdbc.queryForList("""
                    SELECT outbox_id, tenant_id, environment_id, event_type, aggregate_type, aggregate_id,
                           correlation_id, payload_json::text AS payload_json, created_at
                    FROM %s
                    WHERE published_at IS NULL
                    ORDER BY created_at ASC
                    LIMIT ?
                    """.formatted(outboxTable), limit);
        } else {
            rows = jdbc.queryForList("""
                    SELECT outbox_id, tenant_id, environment_id, event_type, aggregate_type, aggregate_id,
                           correlation_id, payload_json::text AS payload_json, created_at
                    FROM %s
                    WHERE status = 'PENDING'
                    ORDER BY created_at ASC
                    LIMIT ?
                    """.formatted(outboxTable), limit);
        }

        if (rows.isEmpty()) {
            return 0;
        }

        Properties props = new Properties();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        props.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5000);
        props.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5000);

        int published = 0;
        try (KafkaProducer<String, String> producer = new KafkaProducer<>(props)) {
            for (Map<String, Object> row : rows) {
                UUID outboxId = (UUID) row.get("outbox_id");
                String tenantId = String.valueOf(row.get("tenant_id"));
                String eventType = String.valueOf(row.get("event_type"));

                String cloudEvent = CanonicalJson.toJson(Map.of(
                        "specversion", "1.0",
                        "id", outboxId.toString(),
                        "type", eventType,
                        "source", "uacrf://outbox/" + outboxTable + "/" + row.get("aggregate_type"),
                        "tenantId", tenantId,
                        "environmentId", String.valueOf(row.get("environment_id")),
                        "correlationId", String.valueOf(row.get("correlation_id")),
                        "data", row.get("payload_json")
                ));

                producer.send(new ProducerRecord<>(topic, tenantId, cloudEvent)).get();
                if (legacySchema) {
                    jdbc.update("UPDATE " + outboxTable + " SET publish_status = 'published' WHERE outbox_event_id = ?", outboxId);
                } else if (publishedAtOnly) {
                    jdbc.update("UPDATE " + outboxTable + " SET published_at = ? WHERE outbox_id = ?",
                            Timestamp.from(Instant.now()), outboxId);
                } else {
                    jdbc.update("UPDATE " + outboxTable + " SET status = 'PUBLISHED', published_at = ? WHERE outbox_id = ?",
                            Timestamp.from(Instant.now()), outboxId);
                }
                published++;
            }
            producer.flush();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to relay outbox events from " + outboxTable + " to Kafka/Redpanda", ex);
        }
        return published;
    }

    public static long countPending(JdbcTemplate jdbc, String outboxTable) {
        if (!isSupportedTable(outboxTable)) {
            throw new IllegalArgumentException("Unsupported outbox table: " + outboxTable);
        }
        String sql;
        if (AGGREGATE_VERSION_TABLES.contains(outboxTable)) {
            sql = "SELECT count(*) FROM " + outboxTable + " WHERE publish_status = 'pending'";
        } else if (PUBLISHED_AT_ONLY_TABLES.contains(outboxTable)) {
            sql = "SELECT count(*) FROM " + outboxTable + " WHERE published_at IS NULL";
        } else {
            sql = "SELECT count(*) FROM " + outboxTable + " WHERE status = 'PENDING'";
        }
        Long count = jdbc.queryForObject(sql, Long.class);
        return count != null ? count : 0L;
    }
}
