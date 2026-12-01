package io.uacrf.discovery;

import io.uacrf.discovery.service.CorrelationWindowService;
import io.uacrf.discovery.service.CorrelationWindowService.RawSignalEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CorrelationWindowServiceTests {

    @Test
    void ordersOutOfOrderEventsEnrichesPartitionSlotAndDeduplicatesRepeats() {
        CorrelationWindowService service = new CorrelationWindowService();
        UUID tenantId = UUID.fromString("11111111-1111-7111-8111-111111111111");
        UUID envId = UUID.fromString("22222222-2222-7222-8222-222222222222");

        Instant t2 = Instant.parse("2026-12-01T12:00:10Z");
        Instant t1 = Instant.parse("2026-12-01T12:00:02Z");

        var batch1 = service.correlateAndDeduplicate(tenantId, envId, List.of(
                new RawSignalEvent("e2", "urn:uacrf:svc:checkout", "GCP", "error_rate", 18.4, t2),
                new RawSignalEvent("e1", "urn:uacrf:svc:checkout", "GCP", "error_rate", 1.2, t1),
                new RawSignalEvent("e1-dup", "urn:uacrf:svc:checkout", "GCP", "error_rate", 1.2, t1)
        ));

        assertEquals(2, batch1.admittedCount());
        assertEquals(1, batch1.deduplicatedCount());
        assertEquals(t1, batch1.events().get(0).observedAt());
        assertEquals(t2, batch1.events().get(1).observedAt());
        assertTrue(batch1.events().get(0).partitionSlot() >= 0 && batch1.events().get(0).partitionSlot() < 12);

        // Cross-batch repeat inside sliding window is suppressed cleanly
        var batch2 = service.correlateAndDeduplicate(tenantId, envId, List.of(
                new RawSignalEvent("e2-repeat", "urn:uacrf:svc:checkout", "GCP", "error_rate", 18.4, t2),
                new RawSignalEvent("e3-aws", "urn:uacrf:svc:payment", "AWS", "latency_p95", 240.0, t2)
        ));
        assertEquals(1, batch2.admittedCount());
        assertEquals(1, batch2.deduplicatedCount());
        assertEquals(3L, service.stats().get("admittedEvents"));
        assertEquals(2L, service.stats().get("deduplicatedEvents"));
    }
}
