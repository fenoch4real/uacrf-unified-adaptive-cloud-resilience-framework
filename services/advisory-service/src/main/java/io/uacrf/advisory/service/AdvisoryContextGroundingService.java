package io.uacrf.advisory.service;

import io.uacrf.advisory.api.AdvisoryDtos.CitationDto;
import io.uacrf.advisory.api.AdvisoryDtos.GroundedContextSummaryDto;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Read-only grounding collector querying S04 Evidence, S06 Graph, S07 Assessment,
 * and S08 Knowledge so advisory drafts cite live operational state without mutating data.
 */
@Service
public class AdvisoryContextGroundingService {

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_MAP_TYPE =
            new ParameterizedTypeReference<>() {};
    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final boolean groundingEnabled;
    private RestClient evidenceClient;
    private RestClient graphClient;
    private RestClient assessmentClient;
    private RestClient knowledgeClient;

    @Autowired
    public AdvisoryContextGroundingService(
            @Value("${uacrf.advisory.grounding.enabled:true}") boolean groundingEnabled,
            @Value("${uacrf.advisory.grounding.evidence-url:http://localhost:8082}") String evidenceUrl,
            @Value("${uacrf.advisory.grounding.graph-url:http://localhost:8082}") String graphUrl,
            @Value("${uacrf.advisory.grounding.assessment-url:http://localhost:8082}") String assessmentUrl,
            @Value("${uacrf.advisory.grounding.knowledge-url:http://localhost:8082}") String knowledgeUrl) {
        this.groundingEnabled = groundingEnabled;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofMillis(400));
        rf.setReadTimeout(Duration.ofMillis(1200));
        this.evidenceClient = RestClient.builder().baseUrl(evidenceUrl).requestFactory(rf).build();
        this.graphClient = RestClient.builder().baseUrl(graphUrl).requestFactory(rf).build();
        this.assessmentClient = RestClient.builder().baseUrl(assessmentUrl).requestFactory(rf).build();
        this.knowledgeClient = RestClient.builder().baseUrl(knowledgeUrl).requestFactory(rf).build();
    }

    public void setClientsForTesting(RestClient evidence, RestClient graph, RestClient assessment, RestClient knowledge) {
        this.evidenceClient = evidence;
        this.graphClient = graph;
        this.assessmentClient = assessment;
        this.knowledgeClient = knowledge;
    }

    public GroundedContextSummaryDto gather(UUID tenantId, UUID environmentId, String contextRef, String queryPrompt) {
        if (!groundingEnabled) {
            return fallbackSummary("Grounding disabled by configuration; empirical verification required.");
        }

        int reachable = 0;
        String graphRevision = contextRef;
        Set<String> qualified = new LinkedHashSet<>();
        Set<String> gaps = new LinkedHashSet<>();
        Set<String> deps = new LinkedHashSet<>();
        Set<String> spofs = new LinkedHashSet<>();
        List<CitationDto> citations = new ArrayList<>();
        String qLower = ((queryPrompt == null ? "" : queryPrompt) + " " + (contextRef == null ? "" : contextRef)).toLowerCase(Locale.ROOT);

        // 1. S04 Evidence Packages
        List<Map<String, Object>> packages = safeGetList(evidenceClient,
                "/v1/evidence/packages?tenantId=" + tenantId + "&environmentId=" + environmentId, tenantId, environmentId);
        if (packages != null) {
            reachable++;
            for (Map<String, Object> pkg : packages) {
                String svc = str(pkg.get("serviceName"), str(pkg.get("serviceCanonicalId"), "service"));
                String readiness = str(pkg.get("recoveryReadiness"), str(pkg.get("completenessStatus"), "UNKNOWN"));
                String pkgId = shortId(str(pkg.get("packageId"), ""));
                citations.add(new CitationDto("EVD-" + pkgId, "Evidence Package",
                        svc + " (" + readiness + " · " + num(pkg.get("availableCount")) + "/" + num(pkg.get("totalRequiredCount")) + " probes)"));
                Object itemsObj = pkg.get("items");
                if (itemsObj instanceof List<?> items) {
                    for (Object rawItem : items) {
                        if (rawItem instanceof Map<?, ?> item) {
                            String qual = String.valueOf(item.get("qualificationState"));
                            String key = String.valueOf(item.get("itemKey"));
                            if ("QUALIFIED".equalsIgnoreCase(qual)) {
                                qualified.add(svc + ":" + key);
                            } else {
                                gaps.add(svc + " probe [" + key + "] state=" + qual);
                            }
                        }
                    }
                } else if (!"READY".equalsIgnoreCase(readiness) && !"QUALIFIED".equalsIgnoreCase(readiness)) {
                    gaps.add(svc + " evidence readiness=" + readiness);
                }
            }
        }

        // 2. S06 Graph Revision & Dependencies
        Map<String, Object> rev = safeGetMap(graphClient,
                "/v1/graph/revisions/current?tenantId=" + tenantId + "&environmentId=" + environmentId, tenantId, environmentId);
        if (rev != null) {
            reachable++;
            graphRevision = str(rev.get("revisionDigest"), graphRevision);
        }
        Map<String, Object> depGraph = safeGetMap(graphClient,
                "/v1/graph/dependencies?tenantId=" + tenantId + "&environmentId=" + environmentId + "&depth=2", tenantId, environmentId);
        if (depGraph != null && depGraph.get("edges") instanceof List<?> edges) {
            if (rev == null) {
                reachable++;
            }
            graphRevision = str(depGraph.get("revisionDigest"), graphRevision);
            for (Object rawEdge : edges) {
                if (rawEdge instanceof Map<?, ?> edge) {
                    String src = String.valueOf(edge.get("sourceCanonicalId"));
                    String rel = String.valueOf(edge.get("relationshipType"));
                    String tgt = String.valueOf(edge.get("targetCanonicalId"));
                    deps.add(src + " -[" + rel + "]-> " + tgt);
                    if (!Boolean.TRUE.equals(edge.get("ownerConfirmed"))) {
                        gaps.add("Unconfirmed dependency edge: " + src + " -> " + tgt);
                    }
                }
            }
        }

        // 3. S07 Assessments & P5 Path Certifications
        List<Map<String, Object>> assessments = safeGetList(assessmentClient,
                "/v1/assessments?tenantId=" + tenantId + "&environmentId=" + environmentId, tenantId, environmentId);
        if (assessments != null) {
            reachable++;
            for (Map<String, Object> assess : assessments) {
                String journey = str(assess.get("journeyName"), "Journey");
                String conclusion = str(assess.get("conclusionStatus"), "PENDING");
                String assessId = shortId(str(assess.get("assessmentId"), ""));
                citations.add(new CitationDto("ASM-" + assessId, "P5 Assessment",
                        journey + " (" + conclusion + " · " + str(assess.get("conclusionHeadline"), "Assessment") + ")"));
                if (assess.get("pathCertifications") instanceof List<?> certs) {
                    for (Object rawCert : certs) {
                        if (rawCert instanceof Map<?, ?> cert) {
                            String certStatus = String.valueOf(cert.get("certificationStatus"));
                            if (!"CERTIFIED".equalsIgnoreCase(certStatus)) {
                                String domains = String.valueOf(cert.get("sharedDomains"));
                                String targetSvc = String.valueOf(cert.get("serviceCanonicalId"));
                                spofs.add(targetSvc + " path certification=" + certStatus + " sharedDomains=" + domains);
                            }
                        }
                    }
                }
                String limits = str(assess.get("limitationsText"), "");
                if (!limits.isBlank()) {
                    gaps.add("Assessment limitation: " + limits);
                }
            }
        }
        List<Map<String, Object>> pathCerts = safeGetList(assessmentClient,
                "/v1/path-certifications?tenantId=" + tenantId + "&environmentId=" + environmentId, tenantId, environmentId);
        if (pathCerts != null) {
            if (assessments == null) {
                reachable++;
            }
            for (Map<String, Object> cert : pathCerts) {
                String certStatus = String.valueOf(cert.get("certificationStatus"));
                if (!"CERTIFIED".equalsIgnoreCase(certStatus) && !"INDEPENDENT".equalsIgnoreCase(certStatus)) {
                    String domains = String.valueOf(cert.get("sharedDomains"));
                    String targetSvc = String.valueOf(cert.get("serviceCanonicalId"));
                    spofs.add(targetSvc + " path certification=" + certStatus + " sharedDomains=" + domains);
                }
            }
        }

        // 4. S08 Knowledge Articles & Runbooks
        List<Map<String, Object>> articles = safeGetList(knowledgeClient,
                "/v1/knowledge/articles?tenantId=" + tenantId + "&environmentId=" + environmentId, tenantId, environmentId);
        if (articles != null) {
            reachable++;
            for (Map<String, Object> art : articles) {
                String status = str(art.get("status"), "");
                if (!"REJECTED".equalsIgnoreCase(status)) {
                    String docCode = str(art.get("docCode"), "KB");
                    String docKind = str(art.get("docKind"), "Runbook");
                    String title = str(art.get("title"), "Approved operational guidance");
                    // Prioritize articles matching query or keep top approved references
                    if (citations.size() < 8 || title.toLowerCase(Locale.ROOT).contains("rollback") || qLower.contains(docCode.toLowerCase(Locale.ROOT))) {
                        citations.add(new CitationDto(docCode, docKind, title + " [" + status + "]"));
                    }
                }
            }
        }

        if (reachable == 0) {
            return fallbackSummary("No live S04/S06/S07/S08 feeds reachable from S09; empirical probe verification required.");
        }
        if (citations.isEmpty()) {
            citations.add(new CitationDto("OPS-BASELINE", "Control Guardrail", "No tenant runbooks or packages registered yet; empirical probe check required."));
        }
        if (qualified.isEmpty() && gaps.isEmpty()) {
            gaps.add("No QUALIFIED operational probes found for tenant context [" + contextRef + "].");
        }

        return new GroundedContextSummaryDto(
                reachable,
                graphRevision,
                qualified.stream().limit(8).toList(),
                gaps.stream().limit(8).toList(),
                deps.stream().limit(8).toList(),
                spofs.stream().limit(6).toList(),
                citations.stream().limit(8).toList()
        );
    }

    public String formatPromptAppendix(GroundedContextSummaryDto summary) {
        return "graphRevision=" + summary.graphRevision()
                + "; liveSources=" + summary.liveSourcesReachable()
                + "; qualified=" + summary.qualifiedItems()
                + "; empiricalGaps=" + summary.empiricalGaps()
                + "; spofFindings=" + summary.spofFindings();
    }

    private GroundedContextSummaryDto fallbackSummary(String gapMessage) {
        return new GroundedContextSummaryDto(
                0,
                "UNBOUND_OFFLINE",
                List.of(),
                List.of(gapMessage),
                List.of(),
                List.of(),
                List.of(new CitationDto("OPS-2210", "Runbook", "Baseline compatibility & empirical verification guardrail"))
        );
    }

    private List<Map<String, Object>> safeGetList(RestClient client, String uri, UUID tenantId, UUID environmentId) {
        try {
            return client.get().uri(uri)
                    .header("X-UACRF-Tenant-Id", tenantId.toString())
                    .header("X-UACRF-Environment-Id", environmentId.toString())
                    .retrieve()
                    .body(LIST_MAP_TYPE);
        } catch (Exception ex) {
            return null;
        }
    }

    private Map<String, Object> safeGetMap(RestClient client, String uri, UUID tenantId, UUID environmentId) {
        try {
            return client.get().uri(uri)
                    .header("X-UACRF-Tenant-Id", tenantId.toString())
                    .header("X-UACRF-Environment-Id", environmentId.toString())
                    .retrieve()
                    .body(MAP_TYPE);
        } catch (Exception ex) {
            return null;
        }
    }

    private static String str(Object obj, String fallback) {
        if (obj == null) return fallback;
        String s = String.valueOf(obj).trim();
        return s.isEmpty() || "null".equals(s) ? fallback : s;
    }

    private static int num(Object obj) {
        return obj instanceof Number n ? n.intValue() : 0;
    }

    private static String shortId(String id) {
        return id.length() >= 8 ? id.substring(0, 8) : (id.isEmpty() ? "0000" : id);
    }
}
