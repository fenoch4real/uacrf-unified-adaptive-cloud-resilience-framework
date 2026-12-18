package io.uacrf.ux;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api")
public class PortalApiController {

    private final UacrfEdgeClient edge;
    private final PortalContextService contextService;

    @Value("${uacrf.sandbox.chaos-url:}")
    private String chaosSandboxUrl = "";

    public PortalApiController(UacrfEdgeClient edge, PortalContextService contextService) {
        this.edge = edge;
        this.contextService = contextService;
    }

    @GetMapping("/bootstrap")
    public Map<String, Object> bootstrap(HttpSession session) {
        return toBootstrapMap(contextService.resolve(session));
    }

    @PostMapping("/context/environment")
    public Map<String, Object> switchEnvironment(@RequestBody Map<String, String> body, HttpSession session) {
        UUID envId = UUID.fromString(body.get("environmentId"));
        session.setAttribute("environmentId", envId);
        session.removeAttribute("actorId");
        session.removeAttribute("actorName");
        return toBootstrapMap(contextService.resolve(session));
    }

    @PostMapping("/context/actor")
    public Map<String, Object> switchActor(@RequestBody Map<String, String> body, HttpSession session) {
        if (contextService.isOidcEnabled()
                || SecurityContextHolder.getContext().getAuthentication() instanceof OAuth2AuthenticationToken) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "OIDC_MANAGED_IDENTITY: Dev actor switcher is disabled when Keycloak/OIDC authentication is active."
            );
        }
        session.setAttribute("actorId", UUID.fromString(body.get("actorId")));
        session.setAttribute("actorName", body.getOrDefault("actorName", "Operator"));
        return toBootstrapMap(contextService.resolve(session));
    }

    @PostMapping("/environments")
    public Map<String, Object> createEnvironment(@RequestBody Map<String, Object> body, HttpSession session) {
        var ctx = contextService.resolve(session);
        String name = String.valueOf(body.getOrDefault("name", "")).trim();
        String rawSlug = String.valueOf(body.getOrDefault("slug", name)).trim();
        String slug = rawSlug.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9-]+", "-")
                .replaceAll("^-+|-+$", "");
        if (slug.isBlank()) {
            slug = "env-" + UUID.randomUUID().toString().substring(0, 8);
        }
        String rawClass = String.valueOf(body.getOrDefault("envClass", "STAGING")).trim().toUpperCase(Locale.ROOT);
        String envClass = "SANDBOX".equals(rawClass) ? "DEV" : rawClass;
        var created = edge.postJson("/v1/tenants/" + ctx.tenantId() + "/environments", ctx.actorId(), null, Map.of(
                "slug", slug,
                "name", name,
                "envClass", envClass
        ));
        if (created != null && created.get("environmentId") != null) {
            session.setAttribute("environmentId", UUID.fromString(String.valueOf(created.get("environmentId"))));
            session.removeAttribute("actorId");
            session.removeAttribute("actorName");
        }
        return Map.of("created", created != null ? created : Map.of(), "bootstrap", toBootstrapMap(contextService.resolve(session)));
    }

    @ExceptionHandler(RestClientResponseException.class)
    public ResponseEntity<byte[]> handleUpstreamRestError(RestClientResponseException ex) {
        byte[] body = ex.getResponseBodyAsByteArray();
        MediaType contentType = ex.getResponseHeaders() != null && ex.getResponseHeaders().getContentType() != null
                ? ex.getResponseHeaders().getContentType()
                : MediaType.APPLICATION_JSON;
        if (body == null || body.length == 0) {
            String msg = ex.getStatusText() != null ? ex.getStatusText() : "Upstream request failed";
            body = ("{\"code\":\"UPSTREAM_ERROR\",\"message\":\"" + msg.replace("\"", "'") + "\"}").getBytes();
        }
        return ResponseEntity.status(ex.getStatusCode()).contentType(contentType).body(body);
    }

    @PostMapping("/sandbox/purge")
    public Map<String, Object> purgeSandboxWorkspace(HttpSession session) {
        var ctx = contextService.resolve(session);
        assertSandboxWritable(ctx);
        Map<String, Object> flushResult = edge.postJson(
                "/v1/environments/" + ctx.environmentId() + ":flush?tenantId=" + ctx.tenantId(),
                ctx.actorId(),
                null,
                Map.of()
        );
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "FLUSHED");
        out.put("environmentId", ctx.environmentId());
        out.put("totalDeletedRows", flushResult != null && flushResult.get("totalDeletedRows") != null
                ? flushResult.get("totalDeletedRows") : 0);
        if (flushResult != null && flushResult.get("services") != null) {
            out.put("services", flushResult.get("services"));
        }
        return out;
    }

    private void assertSandboxWritable(PortalContextService.ResolvedContext ctx) {
        if (!contextService.isSandboxFlushEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SANDBOX_FLUSH_DISABLED: Sandbox mutations are disabled.");
        }
        if (isProductionEnvironment(ctx.activeEnvironment())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "PRODUCTION_FLUSH_FORBIDDEN: Cannot purge data in a PRODUCTION environment.");
        }
    }

    private static boolean isProductionEnvironment(Map<String, Object> env) {
        if (env == null) return false;
        if (Boolean.TRUE.equals(env.get("production"))) return true;
        String kind = String.valueOf(env.getOrDefault("envClass", env.getOrDefault("kind", ""))).toUpperCase(Locale.ROOT);
        return "PRODUCTION".equals(kind) || "REGULATED".equals(kind);
    }

    @GetMapping("/pages/{page}")
    public Map<String, Object> pageData(
            @PathVariable String page,
            @RequestParam(required = false) String service,
            @RequestParam(required = false) String journeyId,
            @RequestParam(required = false) String assessmentId,
            HttpSession session) {
        var ctx = contextService.resolve(session);
        UUID tid = ctx.tenantId();
        UUID eid = ctx.environmentId();
        String qs = "?tenantId=" + tid + "&environmentId=" + eid;

        return switch (page) {
            case "overview" -> buildOverview(tid, eid, qs);
            case "setup" -> Map.of(
                    "sectorTemplates", edge.getList("/v1/sectors/templates", Map.class),
                    "connections", edge.getList("/v1/connections" + qs, Map.class),
                    "inventoryProfiles", edge.getList("/v1/inventory/profiles", Map.class),
                    "services", edge.getList("/v1/services" + qs, Map.class),
                    "journeys", edge.getList("/v1/customer-journeys" + qs, Map.class),
                    "owners", edge.getList("/v1/owner-candidates" + qs, Map.class),
                    "assessments", edge.getList("/v1/assessments" + qs, Map.class)
            );
            case "journeys" -> Map.of(
                    "journeys", edge.getList("/v1/customer-journeys" + qs, Map.class),
                    "services", edge.getList("/v1/services" + qs, Map.class),
                    "agents", edge.getList("/v1/agent-workloads" + qs, Map.class)
            );
            case "journey-detail" -> Map.of(
                    "journey", journeyId != null ? edge.getObjectOrEmpty("/v1/customer-journeys/" + journeyId + qs) : Map.of(),
                    "services", edge.getList("/v1/services" + qs, Map.class),
                    "agents", edge.getList("/v1/agent-workloads" + qs, Map.class)
            );
            case "services" -> buildServices(qs);
            case "agents" -> Map.of(
                    "agents", edge.getList("/v1/agent-workloads" + qs, Map.class),
                    "services", edge.getList("/v1/services" + qs, Map.class),
                    "owners", edge.getList("/v1/owner-candidates" + qs, Map.class)
            );
            case "resources" -> Map.of(
                    "resources", edge.getList("/v1/shared-resources" + qs, Map.class),
                    "owners", edge.getList("/v1/owner-candidates" + qs, Map.class)
            );
            case "dependencies" -> {
                String depUrl = "/v1/graph/dependencies" + qs + "&depth=3&includeUncertain=true";
                if (service != null && !service.isBlank()) {
                    depUrl += "&focusCanonicalId=" + java.net.URLEncoder.encode(service, java.nio.charset.StandardCharsets.UTF_8);
                }
                Map<?, ?> graph = edge.getObjectOrEmpty(depUrl);
                List<?> graphNodes = graph.get("nodes") instanceof List<?> nl ? nl : List.of();
                List<?> graphEdges = graph.get("edges") instanceof List<?> el ? el : List.of();
                yield Map.of(
                        "nodes", graphNodes,
                        "edges", graphEdges,
                        "focusCanonicalId", graph.get("focusCanonicalId") != null ? graph.get("focusCanonicalId") : "ALL_SERVICES",
                        "revisionDigest", graph.get("revisionDigest") != null ? graph.get("revisionDigest") : "rev-initial",
                        "nonCausationNotice", graph.get("nonCausationNotice") != null ? graph.get("nonCausationNotice") : "",
                        "discoveredEdges", edge.getList("/v1/discovery/edges" + qs, Map.class),
                        "services", edge.getList("/v1/services" + qs, Map.class),
                        "sharedResources", edge.getList("/v1/shared-resources" + qs, Map.class),
                        "certifications", edge.getList("/v1/path-certifications" + qs, Map.class)
                );
            }
            case "ai-dependencies" -> Map.of(
                    "aspects", edge.getList("/v1/evidence/ai-dependencies" + qs, Map.class),
                    "agents", edge.getList("/v1/agent-workloads" + qs, Map.class)
            );
            case "evidence", "evidence-quality" -> Map.of(
                    "packages", edge.getList("/v1/evidence/packages" + qs, Map.class)
            );
            case "assess" -> Map.of(
                    "assessments", edge.getList("/v1/assessments" + qs, Map.class),
                    "journeys", edge.getList("/v1/customer-journeys" + qs, Map.class),
                    "certifications", edge.getList("/v1/path-certifications" + qs, Map.class),
                    "replays", edge.getList("/v1/decision-replays" + qs, Map.class)
            );
            case "assess-report" -> Map.of(
                    "assessment", assessmentId != null ? edge.getObjectOrEmpty("/v1/assessments/" + assessmentId + qs) : Map.of(),
                    "reviews", List.of(),
                    "certifications", edge.getList("/v1/path-certifications" + qs, Map.class)
            );
            case "control", "control-approvals" -> buildControl(tid, eid, qs, service);
            case "recover" -> Map.of(
                    "executions", edge.getList("/v1/recovery/executions" + qs, Map.class),
                    "authorizations", edge.getList("/v1/policy/authorizations" + qs, Map.class),
                    "proposals", edge.getList("/v1/policy/proposals" + qs, Map.class),
                    "killSwitch", edge.getObjectOrEmpty("/v1/recovery/kill-switch" + qs),
                    "liveMode", edge.getObjectOrEmpty("/v1/recovery/live-mode" + qs),
                    "services", edge.getList("/v1/services" + qs, Map.class)
            );
            case "knowledge" -> Map.of(
                    "articles", edge.getList("/v1/knowledge/articles" + qs, Map.class),
                    "learningItems", edge.getList("/v1/learning/items" + qs, Map.class),
                    "adaptations", edge.getList("/v1/adaptations" + qs, Map.class)
            );
            case "advisory", "advisory-setup" -> Map.of(
                    "findings", edge.getList("/v1/advisory/findings" + qs, Map.class),
                    "runs", edge.getList("/v1/orchestration-runs" + qs, Map.class),
                    "services", edge.getList("/v1/services" + qs, Map.class),
                    "toggle", edge.getObjectOrEmpty("/v1/advisory/toggle" + qs)
            );
            case "assurance" -> Map.of(
                    "rooms", edge.getList("/v1/assurance-rooms" + qs, Map.class),
                    "assessments", edge.getList("/v1/assessments" + qs, Map.class),
                    "packages", edge.getList("/v1/evidence/packages" + qs, Map.class)
            );
            case "compute" -> Map.of(
                    "placements", edge.getList("/v1/compute-placements" + qs, Map.class),
                    "services", edge.getList("/v1/services" + qs, Map.class),
                    "aliases", edge.getList("/v1/provider-aliases" + qs, Map.class)
            );
            case "models" -> Map.of(
                    "models", edge.getList("/v1/models" + qs, Map.class),
                    "trainingPolicy", edge.getObjectOrEmpty("/v1/models/training-policy" + qs),
                    "trainingJobs", edge.getList("/v1/models/training-jobs" + qs, Map.class)
            );
            case "orchestration" -> Map.of(
                    "runs", edge.getList("/v1/orchestration-runs" + qs, Map.class)
            );
            case "experiments" -> Map.of(
                    "experiments", edge.getList("/v1/experiments" + qs, Map.class),
                    "services", edge.getList("/v1/services" + qs, Map.class)
            );
            case "settings-connections" -> Map.of(
                    "connections", edge.getList("/v1/connections" + qs, Map.class),
                    "observations", edge.getList("/v1/telemetry/events" + qs, Map.class),
                    "adapters", edge.getList("/v1/telemetry/adapters", Map.class),
                    "inventoryProfiles", edge.getList("/v1/inventory/profiles", Map.class),
                    "streamPolicy", edge.getObjectOrEmpty("/v1/telemetry/stream-policy" + qs),
                    "serviceCandidates", edge.getList("/v1/discovery/service-candidates" + qs + "&excludeRegistered=true", Map.class),
                    "services", edge.getList("/v1/services" + qs, Map.class)
            );
            case "settings-access", "settings-roles", "settings-audit" -> Map.of(
                    "memberships", edge.getList("/v1/memberships" + qs, Map.class),
                    "invites", edge.getList("/v1/invites" + qs, Map.class),
                    "principals", edge.getList("/v1/principals" + qs, Map.class),
                    "grants", edge.getList("/v1/grants/decisions" + qs, Map.class)
            );
            case "settings-webhooks" -> Map.of(
                    "webhooks", edge.getList("/v1/reporting/webhooks" + qs, Map.class),
                    "deliveries", edge.getList("/v1/reporting/webhooks/deliveries" + qs, Map.class),
                    "freezeState", edge.getObjectOrEmpty("/v1/reporting/integrations/oncall-freeze" + qs)
            );
            case "settings-billing" -> Map.of(
                    "billingPlans", edge.getList("/v1/reporting/billing/plans", Map.class),
                    "billingStatus", edge.getObjectOrEmpty("/v1/reporting/billing/status" + qs),
                    "gatewayConfig", edge.getObjectOrEmpty("/v1/reporting/billing/gateway-config" + qs),
                    "subscription", edge.getObjectOrEmpty("/v1/reporting/billing/subscription" + qs),
                    "invoices", edge.getList("/v1/reporting/billing/invoices" + qs, Map.class),
                    "metering", edge.getList("/v1/reporting/metering" + qs, Map.class)
            );
            case "settings-admin-suite" -> Map.of(
                    "engagements", edge.getList("/v1/reporting/engagements" + qs, Map.class),
                    "sectorTemplates", edge.getList("/v1/sectors/templates", Map.class),
                    "finops", edge.getObjectOrEmpty("/v1/reporting/finops" + qs)
            );
            default -> Map.of();
        };
    }

    @RequestMapping("/v1/**")
    public ResponseEntity<byte[]> proxyV1ToEdge(
            HttpServletRequest request,
            @RequestBody(required = false) byte[] body,
            HttpSession session) {
        var ctx = contextService.resolve(session);
        String downstreamPath = request.getRequestURI().substring("/api".length())
                + (request.getQueryString() != null ? "?" + request.getQueryString() : "");
        if (downstreamPath.startsWith("/v1/internal/") && !contextService.isSandboxFlushEnabled()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).contentType(MediaType.APPLICATION_JSON)
                    .body("{\"code\":\"FORBIDDEN_INTERNAL_ROUTE\",\"message\":\"Internal endpoint blocked\"}".getBytes());
        }
        return edge.forwardRaw(
                HttpMethod.valueOf(request.getMethod()),
                downstreamPath,
                ctx.tenantId(),
                ctx.actorId(),
                request.getHeader("Idempotency-Key"),
                body
        );
    }

    private Map<String, Object> buildOverview(UUID tid, UUID eid, String qs) {
        var evals = edge.getList("/v1/control/evaluations" + qs, Map.class);
        var conns = edge.getList("/v1/connections" + qs, Map.class);
        var assessments = edge.getList("/v1/assessments" + qs, Map.class);
        var proposals = edge.getList("/v1/policy/proposals" + qs, Map.class);
        var services = edge.getList("/v1/services" + qs, Map.class);
        var journeys = edge.getList("/v1/customer-journeys" + qs, Map.class);
        var executions = edge.getList("/v1/recovery/executions" + qs, Map.class);
        return Map.of(
                "evaluations", evals,
                "connections", conns,
                "assessments", assessments,
                "proposals", proposals,
                "services", services,
                "journeys", journeys,
                "executions", executions
        );
    }

    private Map<String, Object> buildServices(String qs) {
        var services = edge.getList("/v1/services" + qs, Map.class);
        var owners = edge.getList("/v1/owner-candidates" + qs, Map.class);
        List<Map> rawCandidates = edge.getList("/v1/discovery/service-candidates" + qs + "&excludeRegistered=true", Map.class);
        List<Map> candidates = new ArrayList<>();
        for (Map<?, ?> c : rawCandidates) {
            if (Boolean.TRUE.equals(c.get("ownerConfirmed"))) {
                continue;
            }
            candidates.add(c);
        }
        return Map.of("services", services, "owners", owners, "candidates", candidates);
    }

    private Map<String, Object> buildControl(UUID tid, UUID eid, String qs, String selectedService) {
        var evals = edge.getList("/v1/control/evaluations" + qs, Map.class);
        var services = edge.getList("/v1/services" + qs, Map.class);
        var journeys = edge.getList("/v1/customer-journeys" + qs, Map.class);
        var proposals = edge.getList("/v1/policy/proposals" + qs, Map.class);
        var authorizations = edge.getList("/v1/policy/authorizations" + qs, Map.class);

        Map<String, Map<?, ?>> evalByService = new LinkedHashMap<>();
        Map<String, Map<?, ?>> evalBySlug = new LinkedHashMap<>();
        for (Map<?, ?> ev : evals) {
            String scid = String.valueOf(ev.get("serviceCanonicalId"));
            evalByService.putIfAbsent(scid, ev);
            evalBySlug.putIfAbsent(canonicalSlug(scid), ev);
        }

        List<Map<String, Object>> fleetRows = new ArrayList<>();
        int normal = 0, degraded = 0, unknown = 0;
        for (Map<?, ?> svc : services) {
            String cid = String.valueOf(svc.get("canonicalId"));
            Map<?, ?> ev = evalByService.getOrDefault(cid, evalBySlug.get(canonicalSlug(cid)));
            String state = ev != null && ev.get("riskState") != null ? String.valueOf(ev.get("riskState")) : "UNKNOWN";
            if ("NORMAL".equals(state)) normal++;
            else if ("UNKNOWN".equals(state)) unknown++;
            else degraded++;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("canonicalId", cid);
            row.put("name", String.valueOf(svc.get("name")));
            row.put("domain", svc.get("domain") != null ? String.valueOf(svc.get("domain")) : "Core");
            row.put("criticality", svc.get("criticality") != null ? String.valueOf(svc.get("criticality")) : "P1");
            row.put("riskState", state);
            row.put("observedSliValue", ev != null && ev.get("observedSliValue") != null ? ev.get("observedSliValue") : "--");
            row.put("journeyName", ev != null && ev.get("journeyName") != null ? String.valueOf(ev.get("journeyName")) : "Unmapped");
            row.put("ownerName", ev != null && ev.get("ownerName") != null ? String.valueOf(ev.get("ownerName")) : "Unassigned");
            fleetRows.add(row);
        }

        Map<?, ?> activeEval = !evals.isEmpty() ? evals.getFirst() : Map.of();
        if (selectedService != null && !selectedService.isBlank()) {
            Map<?, ?> picked = evalByService.getOrDefault(selectedService, evalBySlug.get(canonicalSlug(selectedService)));
            if (picked != null) {
                activeEval = picked;
            }
        }

        return Map.of(
                "evaluation", activeEval,
                "evaluations", evals,
                "services", services,
                "journeys", journeys,
                "fleetRows", fleetRows,
                "fleetSummary", Map.of("total", fleetRows.size(), "normal", normal, "degraded", degraded, "unknown", unknown, "journeys", journeys.size()),
                "proposals", proposals,
                "authorizations", authorizations
        );
    }

    private static String canonicalSlug(String canonicalId) {
        if (canonicalId == null) return "";
        String lower = canonicalId.trim().toLowerCase();
        int idx = lower.lastIndexOf(':');
        return idx >= 0 && idx + 1 < lower.length() ? lower.substring(idx + 1) : lower;
    }

    private Map<String, Object> toBootstrapMap(PortalContextService.ResolvedContext ctx) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenantId", ctx.tenantId());
        out.put("environmentId", ctx.environmentId());
        out.put("actorId", ctx.actorId());
        out.put("actorName", ctx.actorName());
        out.put("oidcAuthenticated", ctx.oidcAuthenticated());
        out.put("oidcEnabled", ctx.oidcEnabled());
        out.put("oidcRoles", ctx.oidcRoles());
        out.put("sandboxFlushEnabled", ctx.sandboxFlushEnabled());
        out.put("chaosSandboxUrl", (!isProductionEnvironment(ctx.activeEnvironment())
                && ctx.sandboxFlushEnabled()
                && chaosSandboxUrl != null
                && !chaosSandboxUrl.isBlank()) ? chaosSandboxUrl : null);
        out.put("environments", ctx.environments());
        out.put("activeEnvironment", ctx.activeEnvironment());
        out.put("actors", ctx.actors());
        return out;
    }
}
