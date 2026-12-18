package io.uacrf.core.evidence;

import java.util.UUID;

/**
 * Root-package Spring Modulith facade allowing S05 Control Evaluation to verify whether
 * a production service has qualified, non-stale S04 evidence before permitting green scores.
 */
public interface EvidenceFreshnessQuery {

    boolean hasQualifiedFreshEvidence(UUID tenantId, UUID environmentId, String serviceCanonicalId);
}
