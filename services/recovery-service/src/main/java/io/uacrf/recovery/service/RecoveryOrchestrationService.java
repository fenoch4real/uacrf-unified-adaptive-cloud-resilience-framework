package io.uacrf.recovery.service;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.recovery.adapter.AwsLiveRecoveryGateway;
import io.uacrf.recovery.adapter.AzureLiveRecoveryGateway;
import io.uacrf.recovery.adapter.GcpLiveRecoveryGateway;
import io.uacrf.recovery.adapter.OciLiveRecoveryGateway;
import io.uacrf.recovery.adapter.ProviderActionAdapter;
import io.uacrf.recovery.api.RecoveryDomainException;
import io.uacrf.recovery.api.RecoveryDtos.*;
import io.uacrf.recovery.temporal.RecoveryWorkflow;
import io.uacrf.recovery.temporal.TemporalRecoveryRunner;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class RecoveryOrchestrationService {

    private final RecoveryRepository repository;
    private final CrossLayerValidator validator;
    private final Map<String, ProviderActionAdapter> adapters;
    private final boolean serverLiveExecutionEnabled;
    private final GcpLiveRecoveryGateway gcpGateway;
    private final AwsLiveRecoveryGateway awsGateway;
    private final AzureLiveRecoveryGateway azureGateway;
    private final OciLiveRecoveryGateway ociGateway;
    private final TemporalRecoveryRunner temporalRunner;

    public RecoveryOrchestrationService(
            RecoveryRepository repository,
            CrossLayerValidator validator,
            List<ProviderActionAdapter> adapterList,
            boolean serverLiveExecutionEnabled,
            GcpLiveRecoveryGateway gcpGateway,
            AwsLiveRecoveryGateway awsGateway,
            AzureLiveRecoveryGateway azureGateway,
            OciLiveRecoveryGateway ociGateway) {
        this(repository, validator, adapterList, serverLiveExecutionEnabled,
                gcpGateway, awsGateway, azureGateway, ociGateway, (TemporalRecoveryRunner) null);
    }

    @Autowired
    public RecoveryOrchestrationService(
            RecoveryRepository repository,
            CrossLayerValidator validator,
            List<ProviderActionAdapter> adapterList,
            @Value("${uacrf.recovery.live-execution.enabled:false}") boolean serverLiveExecutionEnabled,
            GcpLiveRecoveryGateway gcpGateway,
            AwsLiveRecoveryGateway awsGateway,
            AzureLiveRecoveryGateway azureGateway,
            OciLiveRecoveryGateway ociGateway,
            ObjectProvider<TemporalRecoveryRunner> temporalRunnerProvider) {
        this(
                repository,
                validator,
                adapterList,
                serverLiveExecutionEnabled,
                gcpGateway,
                awsGateway,
                azureGateway,
                ociGateway,
                temporalRunnerProvider != null ? temporalRunnerProvider.getIfAvailable() : null
        );
    }

    public RecoveryOrchestrationService(
            RecoveryRepository repository,
            CrossLayerValidator validator,
            List<ProviderActionAdapter> adapterList,
            boolean serverLiveExecutionEnabled,
            GcpLiveRecoveryGateway gcpGateway,
            AwsLiveRecoveryGateway awsGateway,
            AzureLiveRecoveryGateway azureGateway,
            OciLiveRecoveryGateway ociGateway,
            TemporalRecoveryRunner temporalRunner) {
        this.repository = repository;
        this.validator = validator;
        this.adapters = adapterList.stream().collect(Collectors.toMap(ProviderActionAdapter::adapterKey, Function.identity()));
        this.serverLiveExecutionEnabled = serverLiveExecutionEnabled;
        this.gcpGateway = gcpGateway;
        this.awsGateway = awsGateway;
        this.azureGateway = azureGateway;
        this.ociGateway = ociGateway;
        this.temporalRunner = temporalRunner;
    }

    public KillSwitchDto getKillSwitch(UUID tenantId, UUID environmentId) {
        return repository.getKillSwitch(tenantId, environmentId);
    }

    public LiveExecutionPolicyDto getLiveExecutionPolicy(UUID tenantId, UUID environmentId) {
        boolean gcpEnabled = gcpGateway != null && gcpGateway.isEnabled();
        boolean awsEnabled = awsGateway != null && awsGateway.isEnabled();
        boolean azureEnabled = azureGateway != null && azureGateway.isEnabled();
        boolean ociEnabled = ociGateway != null && ociGateway.isEnabled();
        return repository.getLiveExecutionPolicy(
                tenantId, environmentId, serverLiveExecutionEnabled, gcpEnabled, awsEnabled, azureEnabled, ociEnabled);
    }

    @Transactional
    public LiveExecutionPolicyDto setLiveExecutionPolicy(UpdateLiveExecutionPolicyRequest req) {
        boolean gcpEnabled = gcpGateway != null && gcpGateway.isEnabled();
        boolean awsEnabled = awsGateway != null && awsGateway.isEnabled();
        boolean azureEnabled = azureGateway != null && azureGateway.isEnabled();
        boolean ociEnabled = ociGateway != null && ociGateway.isEnabled();
        var policy = repository.setLiveExecutionPolicy(
                req.tenantId(), req.environmentId(), req.enabled(), req.reason(), req.updatedBy(),
                serverLiveExecutionEnabled, gcpEnabled, awsEnabled, azureEnabled, ociEnabled);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "recovery.live_mode.updated",
                "LiveExecutionPolicy", req.environmentId().toString(), UUID.randomUUID(), CanonicalJson.toJson(policy));
        return policy;
    }

    @Transactional
    public KillSwitchDto setKillSwitch(UpdateKillSwitchRequest req) {
        var ks = repository.setKillSwitch(req.tenantId(), req.environmentId(), req.active(), req.reason(), req.updatedBy());
        repository.insertOutbox(req.tenantId(), req.environmentId(), "recovery.kill_switch.updated",
                "KillSwitch", req.environmentId().toString(), UUID.randomUUID(), CanonicalJson.toJson(ks));
        return ks;
    }

    public List<RecoveryExecutionDto> listExecutions(UUID tenantId, UUID environmentId) {
        return repository.listExecutions(tenantId, environmentId);
    }

    @Transactional
    public RecoveryExecutionDto executeRecovery(ExecuteRecoveryRequest req) {
        KillSwitchDto ks = repository.getKillSwitch(req.tenantId(), req.environmentId());
        if (ks.active()) {
            throw new RecoveryDomainException(HttpStatus.CONFLICT, "KILL_SWITCH_ACTIVE",
                    "Recovery execution blocked: operator kill switch is ACTIVE (" + ks.reason() + ").");
        }

        BoundedRecoveryAuthorization auth = req.authorization();
        if (auth.expiresAt() == null || !auth.expiresAt().isAfter(Instant.now())) {
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "AUTHORIZATION_EXPIRED",
                    "BoundedRecoveryAuthorization expired.");
        }

        if (!req.tenantId().toString().equals(auth.tenantId()) || !req.environmentId().toString().equals(auth.environmentId())) {
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "TENANT_OR_ENV_MISMATCH",
                    "Authorization does not match requested tenant or environment.");
        }

        if (!req.adapterKey().equals(auth.audience())) {
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "AUDIENCE_MISMATCH",
                    "Requested adapter [" + req.adapterKey() + "] != signed audience [" + auth.audience() + "].");
        }

        if (auth.targetCanonicalIds() == null || !auth.targetCanonicalIds().contains(req.requestedTargetCanonicalId())) {
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "TARGET_SUBSTITUTION_FORBIDDEN",
                    "Target substitution blocked: [" + req.requestedTargetCanonicalId() + "] is outside allowlisted targets.");
        }

        ProviderActionAdapter adapter = adapters.get(req.adapterKey());
        if (adapter == null || !adapter.supportsAction(auth.actionType())) {
            throw new RecoveryDomainException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_ADAPTER_OR_ACTION",
                    "Adapter " + req.adapterKey() + " does not support " + auth.actionType());
        }

        boolean freshNonce = repository.tryConsumeNonce(auth.nonce(), UUID.fromString(auth.authorizationId()));
        if (!freshNonce) {
            throw new RecoveryDomainException(HttpStatus.CONFLICT, "NONCE_REPLAY_DETECTED",
                    "Single-use authorization nonce [" + auth.nonce() + "] has already been consumed.");
        }

        LiveExecutionPolicyDto livePolicy = getLiveExecutionPolicy(req.tenantId(), req.environmentId());
        boolean liveExecution = "LIVE_MUTATION_ENABLED".equals(livePolicy.effectiveMode());

        Instant startedAt = Instant.now();
        boolean compensated;
        String finalState;
        String summary;
        List<ValidationStepResult> validationSteps;

        if (temporalRunner != null && temporalRunner.isEnabled()) {
            RecoveryWorkflow.WorkflowOutcome wfOutcome = temporalRunner.executeBoundedRecovery(
                    auth, req.adapterKey(), req.requestedTargetCanonicalId(),
                    req.requestedTargetVersion(), req.simulateProbeFailure()
            );
            compensated = wfOutcome.compensated();
            finalState = wfOutcome.workflowState();
            summary = "[Temporal Durable Workflow] " + wfOutcome.summary();
            validationSteps = parseTemporalSteps(wfOutcome.validationSteps());
        } else {
            var actionResult = adapter.execute(auth, req.requestedTargetCanonicalId(), req.requestedTargetVersion(), liveExecution);
            var validation = validator.validateExecution(
                    req.tenantId(), req.environmentId(), req.requestedTargetCanonicalId(),
                    auth.actionType(), req.simulateProbeFailure(), !liveExecution);

            compensated = false;
            finalState = "SUCCEEDED";
            summary = actionResult.summary();
            validationSteps = validation.steps();

            if (!validation.passed()) {
                String priorVersion = (req.previousVersion() != null && !req.previousVersion().isBlank())
                        ? req.previousVersion().trim()
                        : (auth.compensationPlanId() != null && !auth.compensationPlanId().isBlank()
                                ? auth.compensationPlanId()
                                : "baseline-prior-verified");
                var compResult = adapter.compensate(auth, req.requestedTargetCanonicalId(), priorVersion, liveExecution);
                compensated = compResult.succeeded();
                finalState = compensated ? "COMPENSATED" : "ESCALATED";
                summary = summary + " | " + compResult.summary();
            }
        }

        boolean validationPassed = "SUCCEEDED".equals(finalState);
        String executionMode = liveExecution ? "LIVE_MUTATION_ENABLED" : "DRY_RUN_SIMULATED";
        String hitlStatus;
        if (!validationPassed) {
            hitlStatus = compensated ? "COMPENSATED_AUTO" : "ESCALATED";
        } else if (liveExecution) {
            hitlStatus = "LIVE_EXECUTED";
        } else {
            hitlStatus = "PROPOSED_AWAITING_HUMAN";
        }

        RecoveryExecutionDto exec = new RecoveryExecutionDto(
                UUID.randomUUID(), req.tenantId(), req.environmentId(), UUID.fromString(auth.authorizationId()),
                auth.nonce(), req.requestedTargetCanonicalId(), auth.actionType(), req.adapterKey(),
                req.requestedTargetVersion(), finalState, summary, validationSteps, compensated,
                req.executedBy(), startedAt, Instant.now(),
                executionMode, hitlStatus, null, null, null
        );
        repository.insertExecution(exec);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "recovery.execution." + finalState.toLowerCase(),
                "RecoveryExecution", exec.executionId().toString(), UUID.randomUUID(), CanonicalJson.toJson(exec));
        return exec;
    }

    private static List<ValidationStepResult> parseTemporalSteps(List<String> encoded) {
        if (encoded == null) {
            return List.of();
        }
        return encoded.stream().map(s -> {
            String[] parts = s.split(":", 4);
            String layer = parts.length > 0 ? parts[0] : "TEMPORAL";
            String probeAndPass = parts.length > 1 ? parts[1] : "probe=true";
            int eq = probeAndPass.indexOf('=');
            String probe = eq > 0 ? probeAndPass.substring(0, eq) : probeAndPass;
            boolean passed = eq > 0 && Boolean.parseBoolean(probeAndPass.substring(eq + 1));
            boolean mandatory = parts.length > 2 ? Boolean.parseBoolean(parts[2]) : true;
            String detail = parts.length > 3 ? parts[3] : "Executed via Temporal activity";
            return new ValidationStepResult(layer, probe, mandatory, passed, detail);
        }).toList();
    }

    @Transactional
    public RecoveryExecutionDto confirmManualExecution(UUID executionId, ConfirmManualRecoveryRequest req) {
        RecoveryExecutionDto existing = repository.findExecution(executionId, req.tenantId(), req.environmentId())
                .orElseThrow(() -> new RecoveryDomainException(HttpStatus.NOT_FOUND, "EXECUTION_NOT_FOUND",
                        "Recovery execution [" + executionId + "] not found in tenant/environment scope."));

        if ("HUMAN_CONFIRMED_VERIFIED".equals(existing.hitlStatus())
                || "HUMAN_ROLLED_BACK".equals(existing.hitlStatus())
                || "LIVE_EXECUTED".equals(existing.hitlStatus())) {
            throw new RecoveryDomainException(HttpStatus.CONFLICT, "EXECUTION_ALREADY_FINALIZED",
                    "Recovery execution [" + executionId + "] is already finalized with hitlStatus=" + existing.hitlStatus() + ".");
        }

        String normalizedOutcome = req.outcome().trim().toUpperCase(java.util.Locale.ROOT);
        String nextHitlStatus = switch (normalizedOutcome) {
            case "EXECUTED_AND_VERIFIED" -> "HUMAN_CONFIRMED_VERIFIED";
            case "EXECUTED_DEGRADED" -> "HUMAN_CONFIRMED_DEGRADED";
            case "ROLLED_BACK_MANUALLY" -> "HUMAN_ROLLED_BACK";
            default -> throw new RecoveryDomainException(HttpStatus.BAD_REQUEST, "INVALID_HITL_OUTCOME",
                    "outcome must be EXECUTED_AND_VERIFIED, EXECUTED_DEGRADED, or ROLLED_BACK_MANUALLY.");
        };

        StringBuilder notes = new StringBuilder();
        if (req.observedHealthSummary() != null && !req.observedHealthSummary().isBlank()) {
            notes.append("[Read-Only Verification] ").append(req.observedHealthSummary().trim());
        }
        if (req.verificationNotes() != null && !req.verificationNotes().isBlank()) {
            if (!notes.isEmpty()) {
                notes.append(" | ");
            }
            notes.append(req.verificationNotes().trim());
        }
        String finalNotes = notes.isEmpty()
                ? "Operator recorded outcome=" + normalizedOutcome
                : notes.toString();

        RecoveryExecutionDto updated = repository.confirmManualExecution(
                executionId, req.tenantId(), req.environmentId(),
                nextHitlStatus, req.confirmedBy().trim(), Instant.now(), finalNotes
        );
        repository.insertOutbox(req.tenantId(), req.environmentId(), "recovery.hitl.confirmed",
                "RecoveryExecution", executionId.toString(), UUID.randomUUID(), CanonicalJson.toJson(updated));
        return updated;
    }
}
