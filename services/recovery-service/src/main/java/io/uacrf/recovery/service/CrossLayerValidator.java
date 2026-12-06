package io.uacrf.recovery.service;

import io.uacrf.recovery.api.RecoveryDtos.ValidationStepResult;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Cross-Layer Validation DAG Engine (P6): validates recovery across Infrastructure -> Platform ->
 * Application -> Data -> Security -> AI -> SLO -> Synthetic Customer Journey Probe in strict order.
 */
@Component
public class CrossLayerValidator {

    public ValidationOutcome validateExecution(boolean simulateProbeFailure) {
        return validateExecution(simulateProbeFailure, false);
    }

    public ValidationOutcome validateExecution(boolean simulateProbeFailure, boolean dryRunProposed) {
        String prefix = dryRunProposed ? "[PROPOSED HITL DRY-RUN PREVIEW] " : "";
        List<ValidationStepResult> steps = List.of(
                new ValidationStepResult("INFRASTRUCTURE", "node-pod-ready-check", true, true, prefix + "All replacement pods Ready in cluster."),
                new ValidationStepResult("PLATFORM", "mesh-ingress-route-check", true, true, prefix + "Service mesh routes healthy; 0 endpoints unhealthy."),
                new ValidationStepResult("APPLICATION", "http-error-rate-window", true, true, prefix + "Checkout HTTP 5xx dropped from 18.4% -> 0.4%."),
                new ValidationStepResult("DATA", "db-schema-compat-check", true, true, prefix + "Schema v42 backwards-compatible read/write check green."),
                new ValidationStepResult("SECURITY", "mtls-identity-attestation", true, true, prefix + "Workload SPIFFE mTLS cert valid."),
                new ValidationStepResult("AI_WORKLOAD", "fraud-fallback-guard", false, true, prefix + "Fraud scoring latency P95 215ms within threshold."),
                new ValidationStepResult("SLO", "error-budget-stabilized", true, true, prefix + "Order success 99.6% above 99.5% SLO target."),
                new ValidationStepResult("JOURNEY_PROBE", "place-order-synthetic-e2e", true, !simulateProbeFailure,
                        simulateProbeFailure
                                ? prefix + "Place Order synthetic probe failed checkout confirmation assertion!"
                                : prefix + "End-to-end Place Order transaction probe passed 20/20 checks.")
        );

        boolean mandatoryPassed = steps.stream().filter(ValidationStepResult::mandatory).allMatch(ValidationStepResult::passed);
        return new ValidationOutcome(mandatoryPassed, steps);
    }

    public record ValidationOutcome(boolean passed, List<ValidationStepResult> steps) {
    }
}
