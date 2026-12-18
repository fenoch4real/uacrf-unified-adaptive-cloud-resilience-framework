package io.uacrf.core;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/**
 * Fail-fast startup guard enforcing production-grade secrets and disabling sandbox flush tools
 * when running with production Spring profiles.
 */
@Component
public class ProdSecurityGuard {

    private static final String DEFAULT_DEV_BILLING_KEY = "uacrf-dev-billing-seal-key-rotate-in-prod";

    private final Environment environment;
    private final boolean sandboxFlushEnabled;
    private final String billingConfigKey;
    private final boolean opaEnabled;
    private final boolean opaStrict;

    public ProdSecurityGuard(
            Environment environment,
            @Value("${uacrf.sandbox.flush-enabled:false}") boolean sandboxFlushEnabled,
            @Value("${uacrf.billing.config-encryption-key:" + DEFAULT_DEV_BILLING_KEY + "}") String billingConfigKey,
            @Value("${uacrf.policy.opa.enabled:false}") boolean opaEnabled,
            @Value("${uacrf.policy.opa.strict-fail-closed:false}") boolean opaStrict) {
        this.environment = environment;
        this.sandboxFlushEnabled = sandboxFlushEnabled;
        this.billingConfigKey = billingConfigKey;
        this.opaEnabled = opaEnabled;
        this.opaStrict = opaStrict;
    }

    @PostConstruct
    void verifyProductionSafety() {
        if (!environment.acceptsProfiles(Profiles.of("prod", "production"))) {
            return;
        }
        if (sandboxFlushEnabled) {
            throw new IllegalStateException("PRODUCTION SAFETY VIOLATION: uacrf.sandbox.flush-enabled must be false in production profiles.");
        }
        if (billingConfigKey == null || billingConfigKey.isBlank() || DEFAULT_DEV_BILLING_KEY.equals(billingConfigKey)) {
            throw new IllegalStateException("PRODUCTION SAFETY VIOLATION: UACRF_BILLING_CONFIG_KEY must override the development default in production.");
        }
        if (!opaEnabled || !opaStrict) {
            throw new IllegalStateException("PRODUCTION SAFETY VIOLATION: uacrf.policy.opa.enabled and strict-fail-closed must both be true in production.");
        }
    }
}
