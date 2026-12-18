package io.uacrf.core.reporting;

import io.uacrf.core.reporting.api.ReportingDtos.RecordMeteringRequest;
import io.uacrf.core.reporting.service.ComplianceAssuranceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ReportingModuleConfig {

    private static final Logger log = LoggerFactory.getLogger(ReportingModuleConfig.class);

    @Bean
    public MeteringRecorder meteringRecorder(ComplianceAssuranceService assuranceService) {
        return (tenantId, environmentId, meterDimension, cloudProvider, quantity, unit) -> {
            if (tenantId == null || environmentId == null || quantity <= 0) {
                return;
            }
            try {
                String provider = (cloudProvider == null || cloudProvider.isBlank()) ? "MULTI_CLOUD" : cloudProvider.trim();
                assuranceService.recordMetering(new RecordMeteringRequest(
                        tenantId, environmentId, meterDimension, provider, quantity, unit
                ));
            } catch (Exception ex) {
                log.debug("Non-fatal metering emission skipped for dim={}: {}", meterDimension, ex.getMessage());
            }
        };
    }
}
