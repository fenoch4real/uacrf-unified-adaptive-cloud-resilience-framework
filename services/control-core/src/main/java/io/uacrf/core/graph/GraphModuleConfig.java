package io.uacrf.core.graph;

import io.uacrf.core.graph.api.GraphDtos.GraphEdgeDto;
import io.uacrf.core.graph.api.GraphDtos.GraphNodeDto;
import io.uacrf.core.graph.service.GraphDriftReconciler;
import io.uacrf.core.graph.service.GraphRepository;
import io.uacrf.core.graph.service.Neo4jGraphGateway;
import io.uacrf.outbox.SandboxEnvironmentResetHook;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

@Configuration
public class GraphModuleConfig {

    @Bean
    SandboxEnvironmentResetHook neo4jSandboxResetHook(Neo4jGraphGateway neo4jGateway) {
        return neo4jGateway::flushEnvironmentSubgraph;
    }

    @Bean
    GraphTopologyQuery graphTopologyQuery(GraphRepository repository, GraphDriftReconciler driftReconciler) {
        return (tenantId, environmentId, serviceCanonicalId) -> {
            List<GraphNodeDto> nodes = repository.listNodes(tenantId, environmentId);
            List<GraphEdgeDto> edges = repository.listEdges(tenantId, environmentId, true);
            String driftStatus = driftReconciler.reconcile(tenantId, environmentId).status();
            if (nodes.isEmpty() || edges.isEmpty()) {
                return new GraphTopologyQuery.GraphSpofInspection(List.of(), driftStatus, nodes.size());
            }

            Map<String, GraphNodeDto> nodeById = new HashMap<>();
            for (GraphNodeDto n : nodes) {
                nodeById.put(n.canonicalId(), n);
            }

            // Count incoming dependencies per target so shared stores/keys/IdPs are spotted reliably
            Map<String, Set<String>> incomingSources = new HashMap<>();
            for (GraphEdgeDto e : edges) {
                incomingSources.computeIfAbsent(e.targetCanonicalId(), k -> new HashSet<>()).add(e.sourceCanonicalId());
            }

            // Reachable subgraph (up to 3 hops from focus service, or full graph if focus omitted)
            Set<String> reachable = new HashSet<>();
            if (serviceCanonicalId != null && !serviceCanonicalId.isBlank() && nodeById.containsKey(serviceCanonicalId)) {
                Queue<String> q = new ArrayDeque<>();
                reachable.add(serviceCanonicalId);
                q.add(serviceCanonicalId);
                int hops = 0;
                while (!q.isEmpty() && hops < 3) {
                    int sz = q.size();
                    for (int i = 0; i < sz; i++) {
                        String cur = q.poll();
                        for (GraphEdgeDto e : edges) {
                            if (e.sourceCanonicalId().equals(cur) && reachable.add(e.targetCanonicalId())) {
                                q.add(e.targetCanonicalId());
                            }
                            if (e.targetCanonicalId().equals(cur) && reachable.add(e.sourceCanonicalId())) {
                                q.add(e.sourceCanonicalId());
                            }
                        }
                    }
                    hops++;
                }
            } else {
                reachable.addAll(nodeById.keySet());
            }

            Map<String, GraphTopologyQuery.SharedControlPlaneCollision> collisions = new LinkedHashMap<>();
            for (GraphEdgeDto e : edges) {
                if (!reachable.contains(e.sourceCanonicalId()) && !reachable.contains(e.targetCanonicalId())) {
                    continue;
                }
                GraphNodeDto tgt = nodeById.get(e.targetCanonicalId());
                if (tgt == null) {
                    continue;
                }
                String domain = mapCriticalDomain(tgt.nodeLabel(), e.relationshipType());
                if (domain == null) {
                    continue;
                }
                boolean explicitSharedFate = "SHARED_FATE".equalsIgnoreCase(e.importance());
                int fanIn = incomingSources.getOrDefault(tgt.canonicalId(), Set.of()).size();
                if (explicitSharedFate || fanIn >= 2) {
                    collisions.putIfAbsent(
                            domain + "::" + tgt.canonicalId(),
                            new GraphTopologyQuery.SharedControlPlaneCollision(
                                    domain, tgt.canonicalId(), tgt.displayName(), e.relationshipType(), e.importance()
                            )
                    );
                }
            }
            return new GraphTopologyQuery.GraphSpofInspection(
                    new ArrayList<>(collisions.values()), driftStatus, nodes.size()
            );
        };
    }

    private static String mapCriticalDomain(String nodeLabel, String relType) {
        String lbl = nodeLabel == null ? "" : nodeLabel.toUpperCase(Locale.ROOT);
        String rel = relType == null ? "" : relType.toUpperCase(Locale.ROOT);
        if ("ENCRYPTIONKEY".equals(lbl) || "USES_KEY".equals(rel)) {
            return "KMS_KEY";
        }
        if ("IDENTITYPROVIDER".equals(lbl) || "USES_IDENTITY".equals(rel)) {
            return "IDP";
        }
        if ("DNSSERVICE".equals(lbl) || "USES_DNS".equals(rel)) {
            return "DNS";
        }
        if ("REGION".equals(lbl) || "AVAILABILITYZONE".equals(lbl)) {
            return "REGION";
        }
        if ("DATABASE".equals(lbl) || "QUEUE".equals(lbl) || "DATASTORE".equals(lbl)) {
            return "DATA_STORE";
        }
        return null;
    }
}
