package io.uacrf.core;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

import static org.assertj.core.api.Assertions.assertThat;

class ControlCoreModulithTest {

    @Test
    void verifiesSpringModulithBoundariesAndAllNineModules() {
        ApplicationModules modules = ApplicationModules.of(ControlCoreApplication.class);
        modules.verify();

        assertThat(modules.stream().map(m -> m.getIdentifier().toString()))
                .containsExactlyInAnyOrder(
                        "identity", "catalog", "evidence", "graph",
                        "assessment", "objectives", "policy", "knowledge", "reporting"
                );
    }
}
