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
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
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

    /**
     * In-process dispatch used by UX01 BFF (UacrfEdgeClient) inside the unified EDGE01 process,
     * eliminating redundant HTTP loopback serialization while preserving all EDGE01 routing,
     * internal-endpoint concealment, tenant claim checks, and flush guardrails.
     */
    public ResponseEntity<byte[]> forwardInProcess(
            HttpMethod method,
            String pathAndQuery,
            UUID tenantId,
            UUID actorId,
            String idempotencyKey,
            String bearerToken,
            byte[] body) {
        String pathOnly = pathAndQuery;
        String queryString = null;
        int qIdx = pathAndQuery.indexOf('?');
        if (qIdx >= 0) {
            pathOnly = pathAndQuery.substring(0, qIdx);
            queryString = pathAndQuery.substring(qIdx + 1);
        }

        if (method == HttpMethod.POST && pathOnly.startsWith("/v1/environments/") && pathOnly.endsWith(":flush")) {
            String rawEnv = pathOnly.substring("/v1/environments/".length(), pathOnly.length() - ":flush".length());
            UUID envId = UUID.fromString(rawEnv);
            UUID resolvedTenant = tenantId != null ? tenantId : parseTenantFromQuery(queryString);
            ResponseEntity<Map<String, Object>> flushResp = flushSandboxInternal(envId, resolvedTenant);
            byte[] jsonBytes = io.uacrf.crypto.CanonicalJson.toJson(flushResp.getBody() != null ? flushResp.getBody() : Map.of())
                    .getBytes(StandardCharsets.UTF_8);
            return ResponseEntity.status(flushResp.getStatusCode())
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(jsonBytes);
        }

        TargetRoute route = resolveTarget(pathOnly);
        if (route == null) {
            String err = "{\"code\":\"NOT_FOUND\",\"message\":\"Endpoint is not exposed via EDGE01\",\"timestamp\":\""
                    + Instant.now() + "\"}";
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(err.getBytes(StandardCharsets.UTF_8));
        }

        Map<String, String> headers = new java.util.LinkedHashMap<>();
        if (actorId != null) headers.put("X-UACRF-Actor-Id", actorId.toString());
        if (tenantId != null) headers.put("X-UACRF-Tenant-Id", tenantId.toString());
        if (idempotencyKey != null && !idempotencyKey.isBlank()) headers.put("Idempotency-Key", idempotencyKey);
        if (bearerToken != null && !bearerToken.isBlank()) headers.put("Authorization", "Bearer " + bearerToken);
        if (body != null && body.length > 0) headers.put("Content-Type", MediaType.APPLICATION_JSON_VALUE);
        String queryTenant = queryTenantString(queryString);
        return forwardDirect(
                route.client(),
                method,
                pathAndQuery,
                queryTenant != null ? queryTenant : (tenantId != null ? tenantId.toString() : null),
                headers.get("X-UACRF-Tenant-Id"),
                headers::get,
                body,
                route.unavailableCode()
        );
    }

    private ResponseEntity<Map<String, Object>> flushSandboxInternal(UUID environmentId, UUID tenantId) {
        if (!sandboxFlushEnabled) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("code", "SANDBOX_FLUSH_DISABLED",
                            "message", "Sandbox environment flushing is disabled in this environment."));
        }
        if (tenantId == null) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("code", "TENANT_REQUIRED", "message", "tenantId is required for environment flush."));
        }

        ResponseEntity<byte[]> tenantError = enforceJwtTenantIfPresent(tenantId);
        if (tenantError != null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .cacheControl(CacheControl.noStore())
                    .body(Map.of("code", "TENANT_CLAIM_MISMATCH",
                            "message", "Authenticated JWT tenant claim does not match requested tenantId."));
        }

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
        targets.put("control-core", identityClient);
        targets.put("discovery", discoveryClient);
        targets.put("recovery", recoveryClient);
        targets.put("advisory", advisoryClient);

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

    @PostMapping("/v1/environments/{environmentId}:flush")
    public ResponseEntity<Map<String, Object>> flushSandboxEnvironment(
            @PathVariable UUID environmentId,
            @RequestParam UUID tenantId,
            HttpServletRequest request) {
        return flushSandboxInternal(environmentId, tenantId);
    }

    private ResponseEntity<byte[]> enforceJwtTenantIfPresent(UUID requestedTenant) {
        AuthClaims claims = extractAuthClaims();
        if (claims != null && claims.tenantId() != null
                && !claims.tenantId().equalsIgnoreCase(requestedTenant.toString())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return null;
    }

    private ResponseEntity<byte[]> forward(RestClient client, HttpServletRequest request,
                                           byte[] body, String unavailableCode) {
        String uri = request.getRequestURI()
                + (request.getQueryString() != null ? "?" + request.getQueryString() : "");
        return forwardDirect(
                client,
                HttpMethod.valueOf(request.getMethod()),
                uri,
                request.getParameter("tenantId"),
                request.getHeader("X-UACRF-Tenant-Id"),
                request::getHeader,
                body,
                unavailableCode
        );
    }

    private ResponseEntity<byte[]> forwardDirect(
            RestClient client,
            HttpMethod method,
            String uri,
            String paramTenant,
            String headerTenant,
            java.util.function.Function<String, String> headerLookup,
            byte[] body,
            String unavailableCode) {
        AuthClaims claims = extractAuthClaims();
        String jwtTenant = claims != null ? claims.tenantId() : null;
        String jwtActorId = claims != null ? claims.actorId() : null;

        if (jwtTenant != null) {
            if ((paramTenant != null && !paramTenant.isBlank() && !jwtTenant.equalsIgnoreCase(paramTenant.trim()))
                    || (headerTenant != null && !headerTenant.isBlank() && !jwtTenant.equalsIgnoreCase(headerTenant.trim()))) {
                String err = "{\"code\":\"TENANT_CLAIM_MISMATCH\",\"message\":\"Authenticated JWT tenant claim does not match requested tenantId.\",\"timestamp\":\""
                        + Instant.now() + "\"}";
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .cacheControl(CacheControl.noStore())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(err.getBytes(StandardCharsets.UTF_8));
            }
        }

        try {
            RestClient.RequestBodySpec spec = client.method(method).uri(uri);
            for (String header : FORWARDED_HEADERS) {
                if (jwtTenant != null && "X-UACRF-Tenant-Id".equalsIgnoreCase(header)) {
                    continue;
                }
                if (jwtActorId != null && "X-UACRF-Actor-Id".equalsIgnoreCase(header)) {
                    continue;
                }
                String value = headerLookup.apply(header);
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
                    .body(err.getBytes(StandardCharsets.UTF_8));
        }
    }

    private TargetRoute resolveTarget(String path) {
        if (matchesAny(path, "/v1/tenants", "/v1/principals", "/v1/owner-candidates",
                "/v1/grants", "/v1/memberships", "/v1/invites")) {
            return new TargetRoute(identityClient, "IDENTITY_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/services", "/v1/agent-workloads", "/v1/customer-journeys",
                "/v1/shared-resources", "/v1/compute-placements", "/v1/provider-aliases", "/v1/sectors")) {
            return new TargetRoute(catalogClient, "CATALOG_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/connections", "/v1/telemetry", "/v1/discovery", "/v1/inventory")) {
            return new TargetRoute(discoveryClient, "DISCOVERY_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/evidence")) {
            return new TargetRoute(evidenceClient, "EVIDENCE_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/graph")) {
            return new TargetRoute(graphClient, "GRAPH_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/assessments", "/v1/path-certifications", "/v1/decision-replays")) {
            return new TargetRoute(assessmentClient, "ASSESSMENT_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/objectives", "/v1/control")) {
            return new TargetRoute(objectivesClient, "OBJECTIVES_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/policy")) {
            return new TargetRoute(policyClient, "POLICY_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/recovery")) {
            return new TargetRoute(recoveryClient, "RECOVERY_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/knowledge", "/v1/learning", "/v1/experiments",
                "/v1/quantitative", "/v1/models", "/v1/adaptations")) {
            return new TargetRoute(knowledgeClient, "KNOWLEDGE_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/advisory", "/v1/orchestration-runs")) {
            return new TargetRoute(advisoryClient, "ADVISORY_UNAVAILABLE");
        }
        if (matchesAny(path, "/v1/reporting", "/v1/assurance-rooms")) {
            return new TargetRoute(reportingClient, "REPORTING_UNAVAILABLE");
        }
        return null;
    }

    private static boolean matchesAny(String path, String... prefixes) {
        for (String prefix : prefixes) {
            if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                return true;
            }
        }
        return false;
    }

    private static String queryTenantString(String queryString) {
        if (queryString == null || queryString.isBlank()) return null;
        for (String pair : queryString.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && "tenantId".equals(pair.substring(0, eq))) {
                return java.net.URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static UUID parseTenantFromQuery(String queryString) {
        String raw = queryTenantString(queryString);
        if (raw == null || raw.isBlank()) return null;
        return UUID.fromString(raw.trim());
    }

    private record TargetRoute(RestClient client, String unavailableCode) {}

    private record AuthClaims(String tenantId, String actorId) {}

    private static AuthClaims extractAuthClaims() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            var jwt = jwtAuth.getToken();
            String claimTenant = jwt.getClaimAsString("tenant_id");
            if (claimTenant == null || claimTenant.isBlank()) {
                claimTenant = jwt.getClaimAsString("tenant");
            }
            String tenant = claimTenant != null && !claimTenant.isBlank() ? claimTenant.trim() : null;
            return new AuthClaims(tenant, resolveActorUuid(jwt.getClaimAsString("uacrf_actor_id"), jwt.getSubject()));
        }
        if (auth instanceof OAuth2AuthenticationToken oauthAuth && oauthAuth.getPrincipal() instanceof OAuth2User user) {
            Map<String, Object> attrs = user.getAttributes();
            Object rawTenant = attrs.getOrDefault("tenant_id", attrs.get("tenant"));
            String tenant = rawTenant != null && !String.valueOf(rawTenant).isBlank() ? String.valueOf(rawTenant).trim() : null;
            Object rawActor = attrs.get("uacrf_actor_id");
            Object sub = attrs.getOrDefault("sub", attrs.get("preferred_username"));
            return new AuthClaims(
                    tenant,
                    resolveActorUuid(rawActor != null ? String.valueOf(rawActor) : null,
                            sub != null ? String.valueOf(sub) : oauthAuth.getName())
            );
        }
        return null;
    }

    private static String resolveActorUuid(String claimActor, String subject) {
        if (claimActor != null && !claimActor.isBlank()) {
            return claimActor.trim();
        }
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
