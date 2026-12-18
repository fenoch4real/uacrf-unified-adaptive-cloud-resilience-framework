package io.uacrf.core.graph;

import java.util.List;
import java.util.UUID;

/**
 * Root-package Spring Modulith facade exposing S06 shared-control-plane SPOF inspection
 * to S07 Resilience Assessment & P5 Failover Path Certification.
 */
public interface GraphTopologyQuery {

    GraphSpofInspection inspectSharedControlPlanes(UUID tenantId, UUID environmentId, String serviceCanonicalId);

    record SharedControlPlaneCollision(
            String domain,
            String canonicalId,
            String displayName,
            String relationshipType,
            String importance
    ) {
    }

    record GraphSpofInspection(
            List<SharedControlPlaneCollision> collisions,
            String driftStatus,
            int inspectedNodes
    ) {
    }
}
