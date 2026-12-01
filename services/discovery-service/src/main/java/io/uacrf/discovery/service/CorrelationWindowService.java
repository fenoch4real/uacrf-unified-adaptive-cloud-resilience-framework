package io.uacrf.discovery.service;

import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * S03 Partitioned Streaming Correlation & Deduplication Engine (FR-ING-004):
 * maintains bounded sliding-window deduplication keys per partition (`tenant:env:subject`),
 * orders out-of-order cloud telemetry events chronologically, and enriches signals with correlation context.
 */
@Service
public class CorrelationWindowService {

    private static final Duration DEFAULT_WINDOW = Duration.ofMinutes(15);
    private static final int MAX_KEYS_PER_PARTITION = 10_000;

    private final Map<String, Map<String, Instant>> seenKeysByPartition = new ConcurrentHashMap<>();
    private final AtomicLong admittedCount = new AtomicLong();
    private final AtomicLong deduplicatedCount = new AtomicLong();

    public CorrelatedBatchResult correlateAndDeduplicate(UUID tenantId, UUID environmentId, List<RawSignalEvent> events) {
        if (events == null || events.isEmpty()) {
            return new CorrelatedBatchResult(0, 0, List.of());
        }
        Instant cutoff = Instant.now().minus(DEFAULT_WINDOW);
        List<RawSignalEvent> ordered = events.stream()
                .sorted(Comparator.comparing(e -> e.observedAt() != null ? e.observedAt() : Instant.EPOCH))
                .toList();

        List<CorrelatedEvent> emitted = new ArrayList<>();
        int duplicates = 0;

        for (RawSignalEvent evt : ordered) {
            String subject = evt.subjectCanonicalId() == null ? "unknown" : evt.subjectCanonicalId().trim();
            String partitionKey = tenantId + ":" + environmentId + ":" + subject;
            String dedupKey = evt.provider() + "|" + evt.metricName() + "|"
                    + (evt.observedAt() != null ? evt.observedAt().toEpochMilli() : 0L) + "|" + evt.value();

            Map<String, Instant> partitionSeen = seenKeysByPartition.computeIfAbsent(partitionKey, k -> new ConcurrentHashMap<>());
            partitionSeen.entrySet().removeIf(entry -> entry.getValue().isBefore(cutoff));
            if (partitionSeen.size() >= MAX_KEYS_PER_PARTITION) {
                partitionSeen.clear();
            }

            if (partitionSeen.putIfAbsent(dedupKey, Instant.now()) != null) {
                duplicates++;
                deduplicatedCount.incrementAndGet();
                continue;
            }

            admittedCount.incrementAndGet();
            int partitionSlot = Math.floorMod(partitionKey.hashCode(), 12);
            emitted.add(new CorrelatedEvent(
                    evt.eventId() != null ? evt.eventId() : UUID.randomUUID().toString(),
                    partitionKey,
                    partitionSlot,
                    subject,
                    evt.provider(),
                    evt.metricName(),
                    evt.value(),
                    evt.observedAt() != null ? evt.observedAt() : Instant.now(),
                    Map.of(
                            "correlationWindowSeconds", String.valueOf(DEFAULT_WINDOW.toSeconds()),
                            "orderedChronologically", "true",
                            "partitionSlot", String.valueOf(partitionSlot)
                    )
            ));
        }
        return new CorrelatedBatchResult(emitted.size(), duplicates, emitted);
    }

    public Map<String, Object> stats() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("activePartitions", seenKeysByPartition.size());
        result.put("admittedEvents", admittedCount.get());
        result.put("deduplicatedEvents", deduplicatedCount.get());
        result.put("windowSeconds", DEFAULT_WINDOW.toSeconds());
        return result;
    }

    public record RawSignalEvent(
            String eventId,
            String subjectCanonicalId,
            String provider,
            String metricName,
            double value,
            Instant observedAt
    ) {
    }

    public record CorrelatedEvent(
            String eventId,
            String partitionKey,
            int partitionSlot,
            String subjectCanonicalId,
            String provider,
            String metricName,
            double value,
            Instant observedAt,
            Map<String, String> enrichment
    ) {
    }

    public record CorrelatedBatchResult(
            int admittedCount,
            int deduplicatedCount,
            List<CorrelatedEvent> events
    ) {
    }
}
