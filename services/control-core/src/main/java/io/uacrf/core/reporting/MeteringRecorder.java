package io.uacrf.core.reporting;

import java.util.UUID;

/**
 * Spring Modulith public boundary enabling domain modules (S02 catalog, S07 assessment)
 * to emit idempotent metered footprint events into S14 reporting without tight coupling.
 */
public interface MeteringRecorder {

    void record(UUID tenantId, UUID environmentId, String meterDimension, String cloudProvider, long quantity, String unit);
}
