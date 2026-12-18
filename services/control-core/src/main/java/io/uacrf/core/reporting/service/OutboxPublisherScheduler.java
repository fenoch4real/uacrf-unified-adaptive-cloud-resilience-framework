package io.uacrf.core.reporting.service;

import io.uacrf.outbox.OutboxKafkaRelay;
import jakarta.annotation.PreDestroy;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Periodically relays all 9 Spring Modulith outbox tables in `uacrf_core` into Kafka/Redpanda
 * and runs a non-blocking Kafka consumer audit loop verifying topic delivery.
 */
@Component
public class OutboxPublisherScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisherScheduler.class);

    private static final List<String> CORE_OUTBOX_TABLES = List.of(
            "reporting.outbox_event",
            "evidence.outbox_event",
            "graph.outbox_event",
            "objectives.outbox_event",
            "assessment.outbox_event",
            "knowledge.outbox_event",
            "policy.outbox_event",
            "foundation.outbox_event",
            "catalog.outbox_event"
    );

    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final String bootstrapServers;
    private final String topic;
    private final int batchSize;
    private final AtomicLong totalRelayed = new AtomicLong();
    private final AtomicLong totalConsumed = new AtomicLong();
    private volatile KafkaConsumer<String, String> auditConsumer;

    public OutboxPublisherScheduler(
            JdbcTemplate jdbc,
            @Value("${uacrf.outbox.relay.enabled:false}") boolean enabled,
            @Value("${uacrf.outbox.relay.bootstrap-servers:localhost:9092}") String bootstrapServers,
            @Value("${uacrf.outbox.relay.topic:uacrf.events.v1}") String topic,
            @Value("${uacrf.outbox.relay.batch-size:50}") int batchSize) {
        this.jdbc = jdbc;
        this.enabled = enabled;
        this.bootstrapServers = bootstrapServers;
        this.topic = topic;
        this.batchSize = Math.max(1, batchSize);
    }

    @Scheduled(fixedDelayString = "${uacrf.outbox.relay.interval-ms:5000}")
    public void relayAndConsumeCycle() {
        if (!enabled || bootstrapServers == null || bootstrapServers.isBlank()) {
            return;
        }
        int relayedNow = 0;
        for (String table : CORE_OUTBOX_TABLES) {
            try {
                relayedNow += OutboxKafkaRelay.relayPendingBatch(jdbc, table, bootstrapServers, topic, batchSize);
            } catch (Exception ex) {
                log.warn("Control-core outbox relay error on table {}: {}", table, ex.getMessage());
                break;
            }
        }
        if (relayedNow > 0) {
            totalRelayed.addAndGet(relayedNow);
            log.debug("Relayed {} control-core outbox events to {}", relayedNow, topic);
        }
        pollConsumerAudit();
    }

    private void pollConsumerAudit() {
        try {
            if (auditConsumer == null) {
                Properties props = new Properties();
                props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
                props.put(ConsumerConfig.GROUP_ID_CONFIG, "uacrf-control-core-audit-v1");
                props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
                props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
                props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");
                props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "true");
                props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, "50");
                props.put(ConsumerConfig.REQUEST_TIMEOUT_MS_CONFIG, "3000");
                auditConsumer = new KafkaConsumer<>(props);
                auditConsumer.subscribe(Collections.singletonList(topic));
            }
            ConsumerRecords<String, String> records = auditConsumer.poll(Duration.ofMillis(150));
            for (ConsumerRecord<String, String> rec : records) {
                totalConsumed.incrementAndGet();
                log.trace("Consumed CloudEvent key={} partition={} offset={}", rec.key(), rec.partition(), rec.offset());
            }
        } catch (Exception ex) {
            log.debug("Kafka consumer audit poll deferred: {}", ex.getMessage());
        }
    }

    public Map<String, Object> getOutboxMetrics() {
        long pending = 0L;
        for (String table : CORE_OUTBOX_TABLES) {
            try {
                pending += OutboxKafkaRelay.countPending(jdbc, table);
            } catch (Exception ignored) {
            }
        }
        return Map.of(
                "relayEnabled", enabled,
                "topic", topic,
                "pendingCount", pending,
                "totalRelayed", totalRelayed.get(),
                "totalConsumed", totalConsumed.get()
        );
    }

    @PreDestroy
    public void shutdown() {
        if (auditConsumer != null) {
            try {
                auditConsumer.close(Duration.ofSeconds(2));
            } catch (Exception ignored) {
            }
        }
    }
}
