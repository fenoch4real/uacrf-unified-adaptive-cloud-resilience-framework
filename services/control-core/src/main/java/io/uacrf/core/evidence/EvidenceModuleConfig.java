package io.uacrf.core.evidence;

import io.uacrf.core.evidence.service.EvidenceRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

@Configuration
public class EvidenceModuleConfig {

    @Bean
    EvidenceFreshnessQuery evidenceFreshnessQuery(
            EvidenceRepository repository,
            @Value("${uacrf.evidence.default-freshness-seconds:3600}") long freshnessSeconds) {
        return (tenantId, environmentId, serviceCanonicalId) -> repository
                .findLatestPackageByService(tenantId, environmentId, serviceCanonicalId)
                .map(pkg -> {
                    boolean notMissing = !"MISSING_REQUIRED".equalsIgnoreCase(pkg.completenessStatus());
                    boolean notUnknownReadiness = !"UNKNOWN".equalsIgnoreCase(pkg.recoveryReadiness());
                    boolean fresh = pkg.updatedAt() != null
                            && pkg.updatedAt().isAfter(Instant.now().minus(Math.max(60L, freshnessSeconds), ChronoUnit.SECONDS));
                    return notMissing && notUnknownReadiness && fresh;
                })
                .orElse(false);
    }
}
