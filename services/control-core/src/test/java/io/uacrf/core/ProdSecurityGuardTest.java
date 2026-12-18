package io.uacrf.core;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProdSecurityGuardTest {

    @Test
    void rejectsDevSecretAndSandboxFlushInProdProfile() {
        MockEnvironment prodEnv = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        prodEnv.setActiveProfiles("prod");

        ProdSecurityGuard badFlush = new ProdSecurityGuard(
                prodEnv, true, "strong-kms-sealed-prod-key-1234567890", true, true);
        assertThatThrownBy(badFlush::verifyProductionSafety)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("flush-enabled");

        ProdSecurityGuard defaultBillingKey = new ProdSecurityGuard(
                prodEnv, false, "uacrf-dev-billing-seal-key-rotate-in-prod", true, true);
        assertThatThrownBy(defaultBillingKey::verifyProductionSafety)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("UACRF_BILLING_CONFIG_KEY");

        ProdSecurityGuard permissiveOpa = new ProdSecurityGuard(
                prodEnv, false, "strong-kms-sealed-prod-key-1234567890", false, false);
        assertThatThrownBy(permissiveOpa::verifyProductionSafety)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("strict-fail-closed");

        ProdSecurityGuard validProd = new ProdSecurityGuard(
                prodEnv, false, "strong-kms-sealed-prod-key-1234567890", true, true);
        assertThatCode(validProd::verifyProductionSafety).doesNotThrowAnyException();
    }
}
