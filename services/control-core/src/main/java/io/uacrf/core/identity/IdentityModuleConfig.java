package io.uacrf.core.identity;

import io.uacrf.core.identity.service.IdentityRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class IdentityModuleConfig {

    @Bean
    EnvironmentScopeQuery environmentScopeQuery(IdentityRepository identityRepository) {
        return (tenantId, environmentId) -> identityRepository.findEnvironment(tenantId, environmentId)
                .map(env -> env.production()
                        || "PRODUCTION".equalsIgnoreCase(env.envClass())
                        || "REGULATED".equalsIgnoreCase(env.envClass()))
                .orElse(true); // Zero-assumption: unknown environment treated conservatively as production
    }
}
