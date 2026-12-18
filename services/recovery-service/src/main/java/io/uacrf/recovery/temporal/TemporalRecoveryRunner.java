package io.uacrf.recovery.temporal;

import io.temporal.client.WorkflowClient;
import io.temporal.client.WorkflowOptions;
import io.temporal.serviceclient.WorkflowServiceStubs;
import io.temporal.serviceclient.WorkflowServiceStubsOptions;
import io.temporal.worker.Worker;
import io.temporal.worker.WorkerFactory;
import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;

/**
 * Connects recovery-service to a durable Temporal cluster when `uacrf.recovery.temporal.enabled=true`
 * so bounded recovery execution, P6 cross-layer validation, and compensation execute inside Temporal sagas.
 */
@Component
public class TemporalRecoveryRunner {

    public static final String TASK_QUEUE = "uacrf-recovery-tq";
    private static final Logger log = LoggerFactory.getLogger(TemporalRecoveryRunner.class);

    private final boolean enabled;
    private final String target;
    private final RecoveryActivitiesImpl activities;
    private volatile WorkflowServiceStubs serviceStubs;
    private volatile WorkflowClient workflowClient;
    private volatile WorkerFactory workerFactory;

    public TemporalRecoveryRunner(
            @Value("${uacrf.recovery.temporal.enabled:false}") boolean enabled,
            @Value("${uacrf.recovery.temporal.target:localhost:7233}") String target,
            RecoveryActivitiesImpl activities) {
        this.enabled = enabled;
        this.target = target;
        this.activities = activities;
    }

    public boolean isEnabled() {
        return enabled;
    }

    @PostConstruct
    public void init() {
        if (!enabled) {
            return;
        }
        try {
            ensureInitialized();
        } catch (Exception ex) {
            log.warn("Temporal server at {} not yet ready on startup (will retry on execution): {}", target, ex.getMessage());
        }
    }

    private synchronized void ensureInitialized() {
        if (workflowClient != null && workerFactory != null) {
            return;
        }
        WorkflowServiceStubsOptions opts = WorkflowServiceStubsOptions.newBuilder()
                .setTarget(target)
                .setRpcTimeout(Duration.ofSeconds(5))
                .build();
        this.serviceStubs = WorkflowServiceStubs.newServiceStubs(opts);
        this.workflowClient = WorkflowClient.newInstance(this.serviceStubs);
        this.workerFactory = WorkerFactory.newInstance(this.workflowClient);
        Worker worker = this.workerFactory.newWorker(TASK_QUEUE);
        worker.registerWorkflowImplementationTypes(RecoveryWorkflowImpl.class);
        worker.registerActivitiesImplementations(activities);
        this.workerFactory.start();
        log.info("Temporal Recovery worker started on task queue '{}' -> {}", TASK_QUEUE, target);
    }

    public RecoveryWorkflow.WorkflowOutcome executeBoundedRecovery(
            BoundedRecoveryAuthorization auth,
            String adapterKey,
            String targetCanonicalId,
            String targetVersion,
            boolean simulateProbeFailure) {
        ensureInitialized();
        RecoveryWorkflow workflow = workflowClient.newWorkflowStub(
                RecoveryWorkflow.class,
                WorkflowOptions.newBuilder()
                        .setTaskQueue(TASK_QUEUE)
                        .setWorkflowId("uacrf-recovery-" + auth.authorizationId() + "-" + UUID.randomUUID().toString().substring(0, 8))
                        .setWorkflowExecutionTimeout(Duration.ofMinutes(5))
                        .build()
        );
        return workflow.executeBoundedRecovery(auth, adapterKey, targetCanonicalId, targetVersion, simulateProbeFailure);
    }

    @PreDestroy
    public void shutdown() {
        if (workerFactory != null) {
            try {
                workerFactory.shutdown();
            } catch (Exception ignored) {
            }
        }
        if (serviceStubs != null) {
            try {
                serviceStubs.shutdown();
            } catch (Exception ignored) {
            }
        }
    }
}
