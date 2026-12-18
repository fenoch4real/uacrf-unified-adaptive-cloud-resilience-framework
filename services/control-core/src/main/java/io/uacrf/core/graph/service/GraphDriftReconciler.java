package io.uacrf.core.graph.service;

import io.uacrf.core.graph.api.GraphDtos.GraphEdgeDto;
import io.uacrf.core.graph.api.GraphDtos.GraphNodeDto;
import io.uacrf.core.graph.api.GraphDtos.ProjectEdgeInput;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Anti-Tamper Graph Reconciliation Scanner & Auto-Healer (FR-GPH-007):
 * Compares PostgreSQL authoritative graph inventory against live Neo4j node counts to detect
 * out-of-band graph mutations (PROJECTED vs. DRIFTED) and automatically re-projects PG truth when drifted.
 */
@Service
public class GraphDriftReconciler {

    private static final Logger log = LoggerFactory.getLogger(GraphDriftReconciler.class);

    private final GraphRepository repository;
    private final Neo4jGraphGateway neo4jGateway;
    private final boolean autoHealEnabled;

    public GraphDriftReconciler(GraphRepository repository, Neo4jGraphGateway neo4jGateway) {
        this(repository, neo4jGateway, true);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public GraphDriftReconciler(
            GraphRepository repository,
            Neo4jGraphGateway neo4jGateway,
            @Value("${uacrf.graph.reconcile.auto-heal:true}") boolean autoHealEnabled) {
        this.repository = repository;
        this.neo4jGateway = neo4jGateway;
        this.autoHealEnabled = autoHealEnabled;
    }

    public ReconciliationReport reconcile(UUID tenantId, UUID environmentId) {
        List<GraphNodeDto> pgNodes = repository.listNodes(tenantId, environmentId);
        long neoCount = neo4jGateway.countProjectedNodesInNeo4j(tenantId, environmentId);
        String rev = repository.latestRevision(tenantId, environmentId)
                .map(r -> r.revisionDigest())
                .orElse("rev-unknown");

        if (neoCount < 0) {
            return new ReconciliationReport(tenantId, environmentId, rev, pgNodes.size(), neoCount,
                    "UNKNOWN", "Neo4j unreachable during drift reconciliation scan.", Instant.now());
        }

        boolean synchronizedState = neoCount == pgNodes.size();
        String status = synchronizedState ? "PROJECTED" : "DRIFTED";
        String message = synchronizedState
                ? "Neo4j live topology matches PostgreSQL canonical projection manifest."
                : "DRIFT DETECTED: PostgreSQL expects " + pgNodes.size() + " nodes, Neo4j has " + neoCount + ".";

        return new ReconciliationReport(tenantId, environmentId, rev, pgNodes.size(), neoCount, status, message, Instant.now());
    }

    public ReconciliationReport reconcileAndHeal(UUID tenantId, UUID environmentId) {
        ReconciliationReport initial = reconcile(tenantId, environmentId);
        if (!"DRIFTED".equals(initial.status()) || !autoHealEnabled) {
            return initial;
        }
        List<GraphNodeDto> pgNodes = repository.listNodes(tenantId, environmentId);
        List<GraphEdgeDto> pgEdges = repository.listEdges(tenantId, environmentId, true);
        if (pgEdges.isEmpty()) {
            return initial;
        }
        Map<String, GraphNodeDto> nodeMap = new HashMap<>();
        for (GraphNodeDto n : pgNodes) {
            nodeMap.put(n.canonicalId(), n);
        }
        List<ProjectEdgeInput> replayInputs = pgEdges.stream().map(e -> {
            GraphNodeDto src = nodeMap.get(e.sourceCanonicalId());
            GraphNodeDto tgt = nodeMap.get(e.targetCanonicalId());
            return new ProjectEdgeInput(
                    e.sourceCanonicalId(),
                    src != null ? src.nodeLabel() : "Service",
                    src != null ? src.displayName() : e.sourceCanonicalId(),
                    e.relationshipType(),
                    e.targetCanonicalId(),
                    tgt != null ? tgt.nodeLabel() : "Service",
                    tgt != null ? tgt.displayName() : e.targetCanonicalId(),
                    e.importance(),
                    e.edgeState(),
                    e.observationSource(),
                    e.ownerConfirmed()
            );
        }).toList();
        boolean healed = neo4jGateway.projectToNeo4j(tenantId, environmentId, replayInputs, initial.revisionDigest());
        if (!healed) {
            return initial;
        }
        ReconciliationReport after = reconcile(tenantId, environmentId);
        log.info("S06 Neo4j auto-heal executed for tenant={} env={} before={} after={} status={}",
                tenantId, environmentId, initial.neo4jNodeCount(), after.neo4jNodeCount(), after.status());
        return after;
    }

    @Scheduled(
            initialDelayString = "${uacrf.graph.reconcile.initial-delay-ms:30000}",
            fixedDelayString = "${uacrf.graph.reconcile.interval-ms:60000}"
    )
    public void scheduledDriftSweep() {
        if (!autoHealEnabled) {
            return;
        }
        try {
            for (var scope : repository.listDistinctScopes()) {
                ReconciliationReport rep = reconcile(scope.tenantId(), scope.environmentId());
                if ("DRIFTED".equals(rep.status())) {
                    reconcileAndHeal(scope.tenantId(), scope.environmentId());
                }
            }
        } catch (Exception ex) {
            log.debug("Scheduled S06 drift sweep skipped: {}", ex.getMessage());
        }
    }

    public record ReconciliationReport(
            UUID tenantId,
            UUID environmentId,
            String revisionDigest,
            int postgresqlNodeCount,
            long neo4jNodeCount,
            String status,
            String message,
            Instant checkedAt
    ) {
    }
}
