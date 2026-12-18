package io.uacrf.discovery.service;

import io.uacrf.outbox.OutboxKafkaRelay;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Periodically drains discovery-service `integration.outbox_event` into Kafka/Redpanda.
 */
@Component
public class OutboxPublisherScheduler {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisherScheduler.class);

    private final JdbcTemplate jdbc;
    private final boolean enabled;
    private final String bootstrapServers;
    private final String topic;
    private final int batchSize;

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
    public void relayOutboxBatch() {
        if (!enabled || bootstrapServers == null || bootstrapServers.isBlank()) {
            return;
        }
        try {
            int relayed = OutboxKafkaRelay.relayPendingBatch(jdbc, "integration.outbox_event", bootstrapServers, topic, batchSize);
            if (relayed > 0) {
                log.debug("Relayed {} discovery outbox events to topic {}", relayed, topic);
            }
        } catch (Exception ex) {
            log.warn("Discovery outbox relay paused cleanly (broker unavailable): {}", ex.getMessage());
        }
    }
}
