package io.uacrf.core.identity;

import java.util.UUID;

/**
 * Root-package Spring Modulith facade exposing environment production classification
 * to S05 Zero-Assumption Control Evaluation.
 */
public interface EnvironmentScopeQuery {

    boolean isProductionEnvironment(UUID tenantId, UUID environmentId);
}
