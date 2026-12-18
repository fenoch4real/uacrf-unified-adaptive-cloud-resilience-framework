package io.uacrf.recovery.temporal;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.recovery.adapter.AwsLiveRecoveryGateway;
import io.uacrf.recovery.adapter.AzureLiveRecoveryGateway;
import io.uacrf.recovery.adapter.GcpLiveRecoveryGateway;
import io.uacrf.recovery.adapter.OciLiveRecoveryGateway;
import io.uacrf.recovery.adapter.ProviderActionAdapter;
import io.uacrf.recovery.service.CrossLayerValidator;
import io.uacrf.recovery.service.RecoveryRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class RecoveryActivitiesImpl implements RecoveryActivities {

    private final Map<String, ProviderActionAdapter> adapters;
    private final CrossLayerValidator validator;
    private final RecoveryRepository repository;
    private final boolean serverLiveExecutionEnabled;
    private final GcpLiveRecoveryGateway gcpGateway;
    private final AwsLiveRecoveryGateway awsGateway;
    private final AzureLiveRecoveryGateway azureGateway;
    private final OciLiveRecoveryGateway ociGateway;

    public RecoveryActivitiesImpl(List<ProviderActionAdapter> adapterList, CrossLayerValidator validator) {
        this(adapterList, validator, (RecoveryRepository) null, false,
                (GcpLiveRecoveryGateway) null, (AwsLiveRecoveryGateway) null,
                (AzureLiveRecoveryGateway) null, (OciLiveRecoveryGateway) null);
    }

    @Autowired
    public RecoveryActivitiesImpl(
            List<ProviderActionAdapter> adapterList,
            CrossLayerValidator validator,
            ObjectProvider<RecoveryRepository> repositoryProvider,
            @Value("${uacrf.recovery.live-execution.enabled:false}") boolean serverLiveExecutionEnabled,
            ObjectProvider<GcpLiveRecoveryGateway> gcpProvider,
            ObjectProvider<AwsLiveRecoveryGateway> awsProvider,
            ObjectProvider<AzureLiveRecoveryGateway> azureProvider,
            ObjectProvider<OciLiveRecoveryGateway> ociProvider) {
        this(
                adapterList,
                validator,
                repositoryProvider != null ? repositoryProvider.getIfAvailable() : null,
                serverLiveExecutionEnabled,
                gcpProvider != null ? gcpProvider.getIfAvailable() : null,
                awsProvider != null ? awsProvider.getIfAvailable() : null,
                azureProvider != null ? azureProvider.getIfAvailable() : null,
                ociProvider != null ? ociProvider.getIfAvailable() : null
        );
    }

    public RecoveryActivitiesImpl(
            List<ProviderActionAdapter> adapterList,
            CrossLayerValidator validator,
            RecoveryRepository repository,
            boolean serverLiveExecutionEnabled,
            GcpLiveRecoveryGateway gcpGateway,
            AwsLiveRecoveryGateway awsGateway,
            AzureLiveRecoveryGateway azureGateway,
            OciLiveRecoveryGateway ociGateway) {
        this.adapters = adapterList.stream().collect(Collectors.toMap(
                ProviderActionAdapter::adapterKey, Function.identity(), (a, b) -> a));
        this.validator = validator;
        this.repository = repository;
        this.serverLiveExecutionEnabled = serverLiveExecutionEnabled;
        this.gcpGateway = gcpGateway;
        this.awsGateway = awsGateway;
        this.azureGateway = azureGateway;
        this.ociGateway = ociGateway;
    }

    private boolean isLiveExecution(BoundedRecoveryAuthorization authorization) {
        if (repository == null || authorization == null) {
            return false;
        }
        try {
            var policy = repository.getLiveExecutionPolicy(
                    UUID.fromString(authorization.tenantId()),
                    UUID.fromString(authorization.environmentId()),
                    serverLiveExecutionEnabled,
                    gcpGateway != null && gcpGateway.isEnabled(),
                    awsGateway != null && awsGateway.isEnabled(),
                    azureGateway != null && azureGateway.isEnabled(),
                    ociGateway != null && ociGateway.isEnabled()
            );
            return "LIVE_MUTATION_ENABLED".equals(policy.effectiveMode());
        } catch (Exception ignored) {
            return false;
        }
    }

    @Override
    public ActionResult executeBoundedAction(
            BoundedRecoveryAuthorization authorization,
            String adapterKey,
            String targetCanonicalId,
            String targetVersion) {
        var adapter = adapters.get(adapterKey);
        if (adapter == null) {
            return new ActionResult(false, "Unknown adapter key: " + adapterKey);
        }
        boolean liveExecution = isLiveExecution(authorization);
        var outcome = adapter.execute(authorization, targetCanonicalId, targetVersion, liveExecution);
        return new ActionResult(outcome.succeeded(), outcome.summary());
    }

    @Override
    public ValidationResult runCrossLayerValidation(boolean simulateProbeFailure) {
        var result = validator.validateExecution(simulateProbeFailure);
        List<String> stepSummaries = result.steps().stream()
                .map(s -> s.layer() + ":" + s.probeName() + "=" + s.passed() + ":" + s.mandatory() + ":" + s.detail())
                .toList();
        return new ValidationResult(result.passed(), stepSummaries);
    }

    @Override
    public ActionResult compensateBoundedAction(
            BoundedRecoveryAuthorization authorization,
            String adapterKey,
            String targetCanonicalId,
            String previousVersion) {
        var adapter = adapters.get(adapterKey);
        if (adapter == null) {
            return new ActionResult(false, "Compensation adapter missing: " + adapterKey);
        }
        boolean liveExecution = isLiveExecution(authorization);
        String resolvedPrev = (previousVersion != null && !previousVersion.isBlank() && !"baseline".equals(previousVersion))
                ? previousVersion
                : (authorization != null && authorization.compensationPlanId() != null && !authorization.compensationPlanId().isBlank()
                        ? authorization.compensationPlanId()
                        : "baseline-prior-verified");
        var outcome = adapter.compensate(authorization, targetCanonicalId, resolvedPrev, liveExecution);
        return new ActionResult(outcome.succeeded(), outcome.summary());
    }
}
