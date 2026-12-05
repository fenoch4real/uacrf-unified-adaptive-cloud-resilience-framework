package io.uacrf.edge;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * EDGE01 API Gateway routing public /v1 paths to S01 and S02 while keeping internal
 * endpoints (e.g. /v1/delegations/exchange) blocked from public ingress and enforcing no-store caching.
 */
@RestController
public class EdgeProxyController {

    private static final List<String> FORWARDED_HEADERS = List.of(
            "Authorization", "X-UACRF-Actor-Id", "X-UACRF-Tenant-Id", "X-UACRF-Environment-Id",
            "Idempotency-Key", "X-Correlation-Id", "If-Match", "Content-Type"
    );

    private final RestClient identityClient;
    private final RestClient catalogClient;
    private final RestClient discoveryClient;
    private final RestClient evidenceClient;
    private final RestClient graphClient;
    private final RestClient assessmentClient;
    private final RestClient objectivesClient;
    private final RestClient policyClient;
    private final RestClient recoveryClient;
    private final RestClient knowledgeClient;
    private final RestClient advisoryClient;
    private final RestClient reportingClient;

    @Value("${uacrf.sandbox.flush-enabled:false}")
    private boolean sandboxFlushEnabled;

    public EdgeProxyController(
            @Value("${uacrf.edge.identity-base-url}") String identityBaseUrl,
            @Value("${uacrf.edge.catalog-base-url}") String catalogBaseUrl,
            @Value("${uacrf.edge.discovery-base-url}") String discoveryBaseUrl,
            @Value("${uacrf.edge.evidence-base-url}") String evidenceBaseUrl,
            @Value("${uacrf.edge.graph-base-url}") String graphBaseUrl,
            @Value("${uacrf.edge.assessment-base-url}") String assessmentBaseUrl,
            @Value("${uacrf.edge.objectives-base-url}") String objectivesBaseUrl,
            @Value("${uacrf.edge.policy-base-url}") String policyBaseUrl,
            @Value("${uacrf.edge.recovery-base-url}") String recoveryBaseUrl,
            @Value("${uacrf.edge.knowledge-base-url}") String knowledgeBaseUrl,
            @Value("${uacrf.edge.advisory-base-url}") String advisoryBaseUrl,
            @Value("${uacrf.edge.reporting-base-url:http://localhost:8093}") String reportingBaseUrl,
            @Value("${uacrf.edge.connect-timeout-ms:2000}") int connectTimeoutMs,
            @Value("${uacrf.edge.read-timeout-ms:10000}") int readTimeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        this.identityClient = RestClient.builder().baseUrl(identityBaseUrl).requestFactory(factory).build();
        this.catalogClient = RestClient.builder().baseUrl(catalogBaseUrl).requestFactory(factory).build();
        this.discoveryClient = RestClient.builder().baseUrl(discoveryBaseUrl).requestFactory(factory).build();
        this.evidenceClient = RestClient.builder().baseUrl(evidenceBaseUrl).requestFactory(factory).build();
        this.graphClient = RestClient.builder().baseUrl(graphBaseUrl).requestFactory(factory).build();
        this.assessmentClient = RestClient.builder().baseUrl(assessmentBaseUrl).requestFactory(factory).build();
        this.objectivesClient = RestClient.builder().baseUrl(objectivesBaseUrl).requestFactory(factory).build();
        this.policyClient = RestClient.builder().baseUrl(policyBaseUrl).requestFactory(factory).build();
        this.recoveryClient = RestClient.builder().baseUrl(recoveryBaseUrl).requestFactory(factory).build();
        this.knowledgeClient = RestClient.builder().baseUrl(knowledgeBaseUrl).requestFactory(factory).build();
        this.advisoryClient = RestClient.builder().baseUrl(advisoryBaseUrl).requestFactory(factory).build();
        this.reportingClient = RestClient.builder().baseUrl(reportingBaseUrl).requestFactory(factory).build();
    }

    @RequestMapping({"/v1/tenants/**", "/v1/principals", "/v1/principals/**", "/v1/owner-candidates",
            "/v1/grants/**", "/v1/memberships", "/v1/memberships/**", "/v1/invites", "/v1/invites/**"})
    public ResponseEntity<byte[]> routeToIdentity(HttpServletRequest request,
                                                  @RequestBody(required = false) byte[] body) {
        return forward(identityClient, request, body, "IDENTITY_UNAVAILABLE");
    }

    @RequestMapping({"/v1/services", "/v1/services/**", "/v1/agent-workloads", "/v1/agent-workloads/**",
            "/v1/customer-journeys", "/v1/customer-journeys/**", "/v1/shared-resources", "/v1/shared-resources/**",
            "/v1/compute-placements", "/v1/compute-placements/**", "/v1/provider-aliases", "/v1/provider-aliases/**",
            "/v1/sectors", "/v1/sectors/**"})
    public ResponseEntity<byte[]> routeToCatalog(HttpServletRequest request,
                                                 @RequestBody(required = false) byte[] body) {
        return forward(catalogClient, request, body, "CATALOG_UNAVAILABLE");
    }

    @RequestMapping({"/v1/connections", "/v1/connections/**", "/v1/telemetry/**", "/v1/discovery/**", "/v1/inventory/**"})
    public ResponseEntity<byte[]> routeToDiscovery(HttpServletRequest request,
                                                   @RequestBody(required = false) byte[] body) {
        return forward(discoveryClient, request, body, "DISCOVERY_UNAVAILABLE");
    }

    @RequestMapping({"/v1/evidence", "/v1/evidence/**"})
    public ResponseEntity<byte[]> routeToEvidence(HttpServletRequest request,
                                                  @RequestBody(required = false) byte[] body) {
        return forward(evidenceClient, request, body, "EVIDENCE_UNAVAILABLE");
    }

    @RequestMapping({"/v1/graph", "/v1/graph/**"})
    public ResponseEntity<byte[]> routeToGraph(HttpServletRequest request,
                                               @RequestBody(required = false) byte[] body) {
        return forward(graphClient, request, body, "GRAPH_UNAVAILABLE");
    }

    @RequestMapping({"/v1/assessments", "/v1/assessments/**", "/v1/path-certifications/**", "/v1/decision-replays/**"})
    public ResponseEntity<byte[]> routeToAssessment(HttpServletRequest request,
                                                    @RequestBody(required = false) byte[] body) {
        return forward(assessmentClient, request, body, "ASSESSMENT_UNAVAILABLE");
    }

    @RequestMapping({"/v1/objectives", "/v1/objectives/**", "/v1/control/**"})
    public ResponseEntity<byte[]> routeToObjectives(HttpServletRequest request,
                                                    @RequestBody(required = false) byte[] body) {
        return forward(objectivesClient, request, body, "OBJECTIVES_UNAVAILABLE");
    }

    @RequestMapping({"/v1/policy", "/v1/policy/**"})
    public ResponseEntity<byte[]> routeToPolicy(HttpServletRequest request,
                                                @RequestBody(required = false) byte[] body) {
        return forward(policyClient, request, body, "POLICY_UNAVAILABLE");
    }

    @RequestMapping({"/v1/recovery", "/v1/recovery/**"})
    public ResponseEntity<byte[]> routeToRecovery(HttpServletRequest request,
                                                  @RequestBody(required = false) byte[] body) {
        return forward(recoveryClient, request, body, "RECOVERY_UNAVAILABLE");
    }

    @RequestMapping({"/v1/knowledge/**", "/v1/learning/**", "/v1/experiments", "/v1/experiments/**",
            "/v1/quantitative/**", "/v1/models", "/v1/models/**", "/v1/adaptations", "/v1/adaptations/**"})
    public ResponseEntity<byte[]> routeToKnowledge(HttpServletRequest request,
                                                   @RequestBody(required = false) byte[] body) {
        return forward(knowledgeClient, request, body, "KNOWLEDGE_UNAVAILABLE");
    }

    @RequestMapping({"/v1/advisory", "/v1/advisory/**", "/v1/orchestration-runs", "/v1/orchestration-runs/**"})
    public ResponseEntity<byte[]> routeToAdvisory(HttpServletRequest request,
                                                  @RequestBody(required = false) byte[] body) {
        return forward(advisoryClient, request, body, "ADVISORY_UNAVAILABLE");
    }

    @RequestMapping({"/v1/reporting/**", "/v1/assurance-rooms", "/v1/assurance-rooms/**"})
    public ResponseEntity<byte[]> routeToReporting(HttpServletRequest request,
                                                   @RequestBody(required = false) byte[] body) {
        return forward(reportingClient, request, body, "REPORTING_UNAVAILABLE");
    }

    @PostMapping("/v1/environments/{environmentId}:flush")
    public ResponseEntity<Map<String, Object>> flushSandboxEnvironment(
            @PathVariable UUID environmentId,
            @RequestParam UUID tenantId,
            HttpServletRequest request) {
        if (!sandboxFlushEnabled) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("code", "SANDBOX_FLUSH_DISABLED",
                            "message", "Sandbox environment flushing is disabled in this environment."));
        }

        ResponseEntity<byte[]> tenantError = enforceJwtTenantIfPresent(request, tenantId);
        if (tenantError != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("code", "TENANT_CLAIM_MISMATCH",
                            "message", "Authenticated JWT tenant claim does not match requested tenantId."));
        }

        // Verify with S01 identity-service that target environment is strictly non-production
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> env = identityClient.get()
                    .uri("/v1/tenants/{tenantId}/environments/{envId}", tenantId, environmentId)
                    .retrieve()
                    .body(Map.class);
            if (env == null || Boolean.TRUE.equals(env.get("production"))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .cacheControl(CacheControl.noStore())
                        .body(Map.of("code", "PRODUCTION_FLUSH_FORBIDDEN",
                                "message", "Refusing to flush a PRODUCTION or REGULATED environment."));
            }
        } catch (RestClientResponseException ex) {
            return ResponseEntity.status(ex.getStatusCode())
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("code", "ENVIRONMENT_LOOKUP_FAILED", "message", ex.getMessage()));
        } catch (ResourceAccessException ex) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("code", "IDENTITY_UNAVAILABLE", "message", "Identity service unreachable"));
        }

        Map<String, RestClient> targets = new java.util.LinkedHashMap<>();
        targets.put("catalog", catalogClient);
        targets.put("discovery", discoveryClient);
        targets.put("evidence", evidenceClient);
        targets.put("graph", graphClient);
        targets.put("assessment", assessmentClient);
        targets.put("objectives", objectivesClient);
        targets.put("policy", policyClient);
        targets.put("recovery", recoveryClient);
        targets.put("knowledge", knowledgeClient);
        targets.put("advisory", advisoryClient);
        targets.put("reporting", reportingClient);

        Map<String, Object> results = new java.util.LinkedHashMap<>();
        int totalDeleted = 0;
        for (var entry : targets.entrySet()) {
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> res = entry.getValue().post()
                        .uri("/v1/internal/sandbox/flush?tenantId={tid}&environmentId={eid}", tenantId, environmentId)
                        .retrieve()
                        .body(Map.class);
                int rows = res != null && res.get("deletedRows") instanceof Number n ? n.intValue() : 0;
                totalDeleted += rows;
                results.put(entry.getKey(), res != null ? res.getOrDefault("status", "FLUSHED") : "FLUSHED");
            } catch (Exception ex) {
                results.put(entry.getKey(), "SKIPPED:" + ex.getClass().getSimpleName());
            }
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(Map.of(
                        "status", "FLUSHED",
                        "tenantId", tenantId.toString(),
                        "environmentId", environmentId.toString(),
                        "totalDeletedRows", totalDeleted,
                        "services", results
                ));
    }

    private ResponseEntity<byte[]> enforceJwtTenantIfPresent(HttpServletRequest request, UUID requestedTenant) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            var jwt = jwtAuth.getToken();
            String claimTenant = jwt.getClaimAsString("tenant_id");
            if (claimTenant == null || claimTenant.isBlank()) {
                claimTenant = jwt.getClaimAsString("tenant");
            }
            if (claimTenant != null && !claimTenant.isBlank()
                    && !claimTenant.trim().equalsIgnoreCase(requestedTenant.toString())) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
            }
        }
        return null;
    }

    private ResponseEntity<byte[]> forward(RestClient client, HttpServletRequest request,
                                           byte[] body, String unavailableCode) {
        String jwtTenant = null;
        String jwtActorId = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            var jwt = jwtAuth.getToken();
            String claimTenant = jwt.getClaimAsString("tenant_id");
            if (claimTenant == null || claimTenant.isBlank()) {
                claimTenant = jwt.getClaimAsString("tenant");
            }
            jwtTenant = claimTenant != null && !claimTenant.isBlank() ? claimTenant.trim() : null;
            jwtActorId = resolveJwtActorId(jwt);

            if (jwtTenant != null) {
                String paramTenant = request.getParameter("tenantId");
                String headerTenant = request.getHeader("X-UACRF-Tenant-Id");
                if ((paramTenant != null && !paramTenant.isBlank() && !jwtTenant.equalsIgnoreCase(paramTenant.trim()))
                        || (headerTenant != null && !headerTenant.isBlank() && !jwtTenant.equalsIgnoreCase(headerTenant.trim()))) {
                    String err = "{\"code\":\"TENANT_CLAIM_MISMATCH\",\"message\":\"Authenticated JWT tenant claim does not match requested tenantId.\",\"timestamp\":\""
                            + Instant.now() + "\"}";
                    return ResponseEntity.status(HttpStatus.FORBIDDEN)
                            .cacheControl(CacheControl.noStore())
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(err.getBytes());
                }
            }
        }

        String uri = request.getRequestURI()
                + (request.getQueryString() != null ? "?" + request.getQueryString() : "");
        try {
            RestClient.RequestBodySpec spec = client.method(HttpMethod.valueOf(request.getMethod())).uri(uri);
            for (String header : FORWARDED_HEADERS) {
                if (jwtTenant != null && "X-UACRF-Tenant-Id".equalsIgnoreCase(header)) {
                    continue;
                }
                if (jwtActorId != null && "X-UACRF-Actor-Id".equalsIgnoreCase(header)) {
                    continue;
                }
                String value = request.getHeader(header);
                if (value != null && !value.isBlank()) {
                    spec.header(header, value);
                }
            }
            if (jwtTenant != null) {
                spec.header("X-UACRF-Tenant-Id", jwtTenant);
            }
            if (jwtActorId != null) {
                spec.header("X-UACRF-Actor-Id", jwtActorId);
            }
            if (body != null && body.length > 0) {
                spec.body(body);
            }
            ResponseEntity<byte[]> upstream = spec.retrieve().toEntity(byte[].class);
            HttpHeaders headers = new HttpHeaders();
            if (upstream.getHeaders().getContentType() != null) {
                headers.setContentType(upstream.getHeaders().getContentType());
            }
            return ResponseEntity.status(upstream.getStatusCode())
                    .cacheControl(CacheControl.noStore())
                    .headers(headers)
                    .body(upstream.getBody());
        } catch (RestClientResponseException ex) {
            HttpHeaders headers = new HttpHeaders();
            if (ex.getResponseHeaders() != null && ex.getResponseHeaders().getContentType() != null) {
                headers.setContentType(ex.getResponseHeaders().getContentType());
            } else {
                headers.setContentType(MediaType.APPLICATION_JSON);
            }
            return ResponseEntity.status(ex.getStatusCode())
                    .cacheControl(CacheControl.noStore())
                    .headers(headers)
                    .body(ex.getResponseBodyAsByteArray());
        } catch (ResourceAccessException ex) {
            String err = "{\"code\":\"" + unavailableCode + "\",\"message\":\"Downstream service unavailable\",\"timestamp\":\""
                    + Instant.now() + "\"}";
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(err.getBytes());
        }
    }

    private static String resolveJwtActorId(org.springframework.security.oauth2.jwt.Jwt jwt) {
        String claimActor = jwt.getClaimAsString("uacrf_actor_id");
        if (claimActor != null && !claimActor.isBlank()) {
            return claimActor.trim();
        }
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(subject.trim()).toString();
        } catch (IllegalArgumentException ex) {
            return UUID.nameUUIDFromBytes(subject.trim().getBytes(StandardCharsets.UTF_8)).toString();
        }
    }
}
