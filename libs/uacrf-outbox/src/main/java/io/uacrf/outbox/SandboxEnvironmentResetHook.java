package io.uacrf.outbox;

import java.util.UUID;

/**
 * Optional callback invoked after transactional environment flush (non-prod only),
 * used e.g. by S06 Neo4jGraphGateway to detach-delete matching Neo4j subgraphs.
 */
@FunctionalInterface
public interface SandboxEnvironmentResetHook {

    void onFlushEnvironment(UUID tenantId, UUID environmentId);
}
