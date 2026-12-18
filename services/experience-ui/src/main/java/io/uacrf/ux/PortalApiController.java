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
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

@RestController
@RequestMapping("/api")
public class PortalApiController {

    private final UacrfEdgeClient edge;
    private final PortalContextService contextService;

    @Value("${uacrf.sandbox.chaos-workbench-url:}")
    private String chaosWorkbenchUrl = "";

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

    @GetMapping("/sandbox/samples")
    public Map<String, Object> listSandboxSamples(HttpSession session) {
        var ctx = contextService.resolve(session);
        boolean isProd = isProductionEnvironment(ctx.activeEnvironment());
        return Map.of(
                "sandboxFlushEnabled", contextService.isSandboxFlushEnabled(),
                "isProduction", isProd,
                "activeEnvironmentId", ctx.environmentId(),
                "samples", SandboxSampleCatalog.listMetadata()
        );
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
        syncChaosWorkbench("/admin/reset", Map.of());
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

    @PostMapping("/sandbox/sample-app")
    public Map<String, Object> loadSandboxSampleApp(
            @RequestBody Map<String, String> body,
            HttpSession session) {
        var ctx = contextService.resolve(session);
        assertSandboxWritable(ctx);
        String key = body.getOrDefault("sampleKey", "");
        SandboxSampleCatalog.SampleProfile profile = SandboxSampleCatalog.find(key);
        if (profile == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown sandbox sampleKey: " + key);
        }
        List<String> trapsUpper = profile.sharedFateTraps().stream().map(t -> t.toUpperCase(Locale.ROOT)).toList();
        boolean hasKms = trapsUpper.stream().anyMatch(t -> t.contains("KMS") || t.contains("VAULT"));
        boolean hasIdp = trapsUpper.stream().anyMatch(t -> t.contains("IDP") || t.contains("ENTRA"));
        boolean hasDns = trapsUpper.stream().anyMatch(t -> t.contains("DNS"));
        return applyCatalogProfile(ctx, profile, 99.6, false, hasKms, hasIdp, hasDns);
    }

    @PostMapping("/sandbox/custom-topology")
    public Map<String, Object> applyCustomSandboxTopology(
            @RequestBody Map<String, Object> body,
            HttpSession session) {
        var ctx = contextService.resolve(session);
        assertSandboxWritable(ctx);
        boolean aws = !Boolean.FALSE.equals(body.get("enableAws"));
        boolean gcp = Boolean.TRUE.equals(body.get("enableGcp"));
        boolean azure = Boolean.TRUE.equals(body.get("enableAzure"));
        boolean oci = Boolean.TRUE.equals(body.get("enableOci"));
        boolean k8sDb = Boolean.TRUE.equals(body.get("includeK8sDb"));
        boolean sharedKms = Boolean.TRUE.equals(body.get("sharedKmsKey"));
        boolean sharedIdp = Boolean.TRUE.equals(body.get("sharedIdp"));
        boolean sharedDns = Boolean.TRUE.equals(body.get("sharedDns"));
        double sliPct = 99.6;
        if (body.get("initialSliPct") != null) {
            try {
                sliPct = Math.max(0.0, Math.min(100.0, Double.parseDouble(String.valueOf(body.get("initialSliPct")))));
            } catch (NumberFormatException ignored) {
                sliPct = 99.6;
            }
        }
        var profile = SandboxSampleCatalog.buildCustomTerraformProfile(aws, gcp, azure, oci, k8sDb, sharedKms, sharedIdp, sharedDns);
        return applyCatalogProfile(ctx, profile, sliPct, true, sharedKms, sharedIdp, sharedDns);
    }

    @GetMapping("/sandbox/faults")
    public Map<String, Object> getSandboxFaults(HttpSession session) {
        var ctx = contextService.resolve(session);
        if (!contextService.isSandboxFlushEnabled() || isProductionEnvironment(ctx.activeEnvironment())) {
            return Map.of("enabled", false, "faults", defaultSandboxFaults());
        }
        return readChaosFaults();
    }

    @PostMapping("/sandbox/faults")
    public Map<String, Object> updateSandboxFaults(
            @RequestBody Map<String, Object> body,
            HttpSession session) {
        var ctx = contextService.resolve(session);
        assertSandboxWritable(ctx);

        Map<String, Object> updates = new LinkedHashMap<>();
        Object rawUpdates = body.get("updates");
        if (rawUpdates instanceof Map<?, ?> m) {
            for (var entry : m.entrySet()) {
                updates.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        } else {
            for (var entry : body.entrySet()) {
                if (!"preset".equals(entry.getKey())) {
                    updates.put(entry.getKey(), entry.getValue());
                }
            }
        }

        String preset = body.get("preset") != null ? String.valueOf(body.get("preset")) : "";
        if ("HEALTHY".equalsIgnoreCase(preset)) {
            updates.putAll(defaultSandboxFaults());
        } else if ("DEGRADE_DB_SLI".equalsIgnoreCase(preset)) {
            updates.put("telemetry_blackout", false);
            updates.put("rds_throttle", true);
            updates.put("redis_latency_ms", 240);
        } else if ("STALE_TELEMETRY".equalsIgnoreCase(preset)) {
            updates.put("telemetry_blackout", true);
        } else if ("SHARED_SPOF_WIDENED".equalsIgnoreCase(preset)) {
            updates.put("graph_widened", true);
            updates.put("shared_dependency_injected", true);
        }

        if (!updates.isEmpty()) {
            syncChaosWorkbench("/admin/faults", Map.of("updates", updates));
        }
        Map<String, Object> current = readChaosFaults();
        @SuppressWarnings("unchecked")
        Map<String, Object> mergedFaults = new LinkedHashMap<>((Map<String, Object>) current.getOrDefault("faults", defaultSandboxFaults()));
        mergedFaults.putAll(updates);

        UUID tid = ctx.tenantId();
        UUID eid = ctx.environmentId();
        String qs = "?tenantId=" + tid + "&environmentId=" + eid;
        List<Map> services = edge.getList("/v1/services" + qs, Map.class);
        List<Map> journeys = edge.getList("/v1/customer-journeys" + qs, Map.class);
        String journeyName = !journeys.isEmpty() && journeys.getFirst().get("name") != null
                ? String.valueOf(journeys.getFirst().get("name"))
                : "Sandbox Resilience Flow";

        boolean stale = Boolean.TRUE.equals(mergedFaults.get("telemetry_blackout"))
                || Boolean.TRUE.equals(mergedFaults.get("collector_auth_failed"));
        double redisLatency = 32.0;
        try {
            if (mergedFaults.get("redis_latency_ms") != null) {
                redisLatency = Double.parseDouble(String.valueOf(mergedFaults.get("redis_latency_ms")));
            }
        } catch (NumberFormatException ignored) {}

        boolean degraded = Boolean.TRUE.equals(mergedFaults.get("rds_throttle"))
                || Boolean.TRUE.equals(mergedFaults.get("dns_degradation"))
                || Boolean.TRUE.equals(mergedFaults.get("network_partition_loss"))
                || Boolean.TRUE.equals(mergedFaults.get("mq_backpressure"))
                || Boolean.TRUE.equals(mergedFaults.get("cosmos_429_throttle"))
                || Boolean.TRUE.equals(mergedFaults.get("container_node_drain"))
                || redisLatency > 150.0;

        double targetSli = stale ? 0.0 : (degraded ? 91.5 : 99.7);
        int evaluatedServices = 0;
        for (int i = 0; i < services.size(); i++) {
            Map<?, ?> svc = services.get(i);
            String cid = String.valueOf(svc.get("canonicalId"));
            String sname = String.valueOf(svc.get("name"));
            double sli = (i == 0 || stale || !degraded) ? targetSli : 99.4;
            edge.postJson("/v1/control/evaluate", ctx.actorId(), null, Map.of(
                    "tenantId", tid,
                    "environmentId", eid,
                    "serviceCanonicalId", cid,
                    "serviceName", sname,
                    "journeyName", journeyName,
                    "ownerName", ctx.actorName(),
                    "orderSuccessRatePct", sli,
                    "telemetryStale", stale
            ));
            evaluatedServices++;
        }

        boolean widened = Boolean.TRUE.equals(mergedFaults.get("graph_widened"))
                || Boolean.TRUE.equals(mergedFaults.get("shared_dependency_injected"));
        String certificationStatus = null;
        if (!services.isEmpty() && widened) {
            String primaryCid = String.valueOf(services.getFirst().get("canonicalId"));
            String primaryName = String.valueOf(services.getFirst().get("name"));
            edge.postJson("/v1/graph/project-edges", ctx.actorId(), null, Map.of(
                    "tenantId", tid,
                    "environmentId", eid,
                    "edges", List.of(Map.ofEntries(
                            Map.entry("sourceCanonicalId", primaryCid),
                            Map.entry("sourceLabel", "Service"),
                            Map.entry("sourceDisplay", primaryName),
                            Map.entry("relationshipType", "USES_KEY"),
                            Map.entry("targetCanonicalId", "urn:uacrf:shared:injected-fault-cmk"),
                            Map.entry("targetLabel", "EncryptionKey"),
                            Map.entry("targetDisplay", "KMS_KEY:injected-widened-cmk"),
                            Map.entry("importance", "SHARED_FATE"),
                            Map.entry("edgeState", "UNCERTAIN"),
                            Map.entry("observationSource", "SANDBOX_FAULT_SIMULATOR"),
                            Map.entry("ownerConfirmed", false)
                    ))
            ));
            Map<String, Object> cert = edge.postJson("/v1/path-certifications", ctx.actorId(), null,
                    SandboxSampleCatalog.buildPathCertificationPayload(tid, eid, null, primaryCid, true, false, false));
            if (cert != null && cert.get("certificationStatus") != null) {
                certificationStatus = String.valueOf(cert.get("certificationStatus"));
            }
        }

        String resultingRisk = stale ? "UNKNOWN" : (degraded ? "CRITICAL" : "NORMAL");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "APPLIED");
        out.put("resultingRiskState", resultingRisk);
        out.put("evaluatedServices", evaluatedServices);
        out.put("targetSliPct", stale ? null : targetSli);
        out.put("telemetryStale", stale);
        if (certificationStatus != null) out.put("certificationStatus", certificationStatus);
        out.put("faults", mergedFaults);
        return out;
    }

    private Map<String, Object> applyCatalogProfile(
            PortalContextService.ResolvedContext ctx,
            SandboxSampleCatalog.SampleProfile profile,
            double initialSliPct,
            boolean runPathCertification,
            boolean sharedKms,
            boolean sharedIdp,
            boolean sharedDns) {
        edge.postJson("/v1/environments/" + ctx.environmentId() + ":flush?tenantId=" + ctx.tenantId(),
                ctx.actorId(), null, Map.of());

        UUID tid = ctx.tenantId();
        UUID eid = ctx.environmentId();
        UUID ownerId = ctx.actorId();
        String qs = "?tenantId=" + tid + "&environmentId=" + eid;
        try {
            List<Map> owners = edge.getList("/v1/owner-candidates" + qs, Map.class);
            if (!owners.isEmpty() && owners.getFirst().get("principalId") != null) {
                ownerId = UUID.fromString(String.valueOf(owners.getFirst().get("principalId")));
            }
        } catch (Exception ignored) {
        }

        for (int i = 0; i < profile.services().size(); i++) {
            String svcName = profile.services().get(i);
            edge.postJson("/v1/services", ctx.actorId(), "ui-sample-" + profile.key() + "-" + i + "-" + UUID.randomUUID(), Map.of(
                    "tenantId", tid,
                    "environmentId", eid,
                    "canonicalId", "urn:uacrf:service:" + svcName,
                    "name", svcName,
                    "domain", profile.provider(),
                    "criticality", i == 0 ? "P0" : "P1",
                    "ownerId", ownerId,
                    "description", profile.title() + " microservice (" + profile.referenceRepo() + ")"
            ));
        }

        String journeyName = "Checkout (" + profile.title() + ")";
        String journeyCanonical = "urn:uacrf:service:" + profile.services().getFirst();
        Map<String, Object> journey = edge.postJson("/v1/customer-journeys", ctx.actorId(),
                "ui-sample-jrn-" + profile.key() + "-" + UUID.randomUUID(), Map.of(
                        "tenantId", tid,
                        "environmentId", eid,
                        "name", journeyName,
                        "purpose", profile.summary(),
                        "ownerId", ownerId,
                        "operatingWindow", "24x7"
                ));
        if (journey != null && journey.get("journeyId") != null) {
            String jid = String.valueOf(journey.get("journeyId"));
            if (journey.get("canonicalId") != null) {
                journeyCanonical = String.valueOf(journey.get("canonicalId"));
            }
            List<Map<String, Object>> steps = List.of(
                    Map.of("sequenceNum", 1, "name", "Ingress & Storefront", "successCondition", "HTTP 200 <= 250ms"),
                    Map.of("sequenceNum", 2, "name", "Payment & Inventory Lock", "successCondition", "Transaction committed < 800ms"),
                    Map.of("sequenceNum", 3, "name", "Order Dispatch", "successCondition", "Order event persisted reliably")
            );
            for (Map<String, Object> step : steps) {
                Map<String, Object> stepBody = new LinkedHashMap<>(step);
                stepBody.put("tenantId", tid);
                stepBody.put("environmentId", eid);
                stepBody.put("timeoutSeconds", 10);
                stepBody.put("failureBehavior", "FAIL_CLOSED_AND_RETRY");
                edge.postJson("/v1/customer-journeys/" + jid + "/steps", ctx.actorId(), null, stepBody);
            }
        }

        edge.postJson("/v1/graph/project-edges", ctx.actorId(), null, Map.of(
                "tenantId", tid,
                "environmentId", eid,
                "edges", SandboxSampleCatalog.buildGraphEdges(profile)
        ));

        for (int i = 0; i < profile.services().size(); i++) {
            String svcName = profile.services().get(i);
            double sli = (i == 0 || initialSliPct >= 99.0) ? initialSliPct : 99.6;
            edge.postJson("/v1/control/evaluate", ctx.actorId(), null, Map.of(
                    "tenantId", tid,
                    "environmentId", eid,
                    "serviceCanonicalId", "urn:uacrf:service:" + svcName,
                    "serviceName", svcName,
                    "journeyName", journeyName,
                    "ownerName", ctx.actorName(),
                    "orderSuccessRatePct", sli,
                    "telemetryStale", false
            ));
        }

        int connectorsCreated = 0;
        for (SandboxSampleCatalog.ConnectorPreview conn : profile.previewConnectors()) {
            edge.postJson("/v1/connections", ctx.actorId(), null, Map.of(
                    "tenantId", tid,
                    "environmentId", eid,
                    "connectionName", conn.connectionName(),
                    "provider", conn.provider(),
                    "accessLevel", "READ_ONLY",
                    "externalAccountId", conn.externalAccountId(),
                    "telemetrySource", "SANDBOX_TERRAFORM_LAB_PREVIEW",
                    "regions", conn.regions(),
                    "continuousEnabled", false
            ));
            connectorsCreated++;
        }

        String certificationStatus = null;
        List<String> sharedDomains = List.of();
        if (runPathCertification) {
            Map<String, Object> assessment = edge.postJson("/v1/assessments", ctx.actorId(), null, Map.of(
                    "tenantId", tid,
                    "environmentId", eid,
                    "journeyCanonicalId", journeyCanonical,
                    "journeyName", journeyName,
                    "failureScenario", "Sandbox Config Proof: KMS/IdP/DNS Path Independence",
                    "scopedServices", profile.services().stream().map(s -> "urn:uacrf:service:" + s).toList(),
                    "serviceOwnerId", ownerId,
                    "serviceOwnerName", ctx.actorName(),
                    "graphRevision", "rev-custom-1"
            ));
            UUID assessmentId = assessment != null && assessment.get("assessmentId") != null
                    ? UUID.fromString(String.valueOf(assessment.get("assessmentId")))
                    : null;
            Map<String, Object> cert = edge.postJson("/v1/path-certifications", ctx.actorId(), null,
                    SandboxSampleCatalog.buildPathCertificationPayload(
                            tid, eid, assessmentId, "urn:uacrf:service:" + profile.services().getFirst(),
                            sharedKms, sharedIdp, sharedDns));
            if (cert != null) {
                certificationStatus = cert.get("certificationStatus") != null ? String.valueOf(cert.get("certificationStatus")) : null;
                if (cert.get("sharedDomains") instanceof List<?> sd) {
                    sharedDomains = sd.stream().map(String::valueOf).toList();
                }
            }
        }

        syncChaosWorkbench("/admin/reset", Map.of());
        syncChaosWorkbench("/case-study/select", Map.of("case_study", profile.chaosCaseStudyKey()));

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("status", "LOADED");
        res.put("sampleKey", profile.key());
        res.put("title", profile.title());
        res.put("provider", profile.provider());
        res.put("servicesCreated", profile.services().size());
        res.put("connectorsCreated", connectorsCreated);
        res.put("journeyName", journeyName);
        res.put("appliedSliPct", initialSliPct);
        if (certificationStatus != null) res.put("certificationStatus", certificationStatus);
        res.put("sharedDomains", sharedDomains);
        return res;
    }

    private Map<String, Object> readChaosFaults() {
        Map<String, Object> defaults = defaultSandboxFaults();
        if (chaosWorkbenchUrl == null || chaosWorkbenchUrl.isBlank()) {
            return Map.of("enabled", true, "chaosReachable", false, "faults", defaults);
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> wb = RestClient.builder().baseUrl(chaosWorkbenchUrl.trim()).build()
                    .get().uri("/admin/workbench-state").retrieve().body(Map.class);
            if (wb != null && wb.get("faults") instanceof Map<?, ?> f) {
                Map<String, Object> merged = new LinkedHashMap<>(defaults);
                for (var e : f.entrySet()) merged.put(String.valueOf(e.getKey()), e.getValue());
                return Map.of(
                        "enabled", true,
                        "chaosReachable", true,
                        "activeCaseStudy", String.valueOf(wb.getOrDefault("activeCaseStudy", "northstar")),
                        "faults", merged
                );
            }
        } catch (Exception ignored) {
        }
        return Map.of("enabled", true, "chaosReachable", false, "faults", defaults);
    }

    private static Map<String, Object> defaultSandboxFaults() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("telemetry_blackout", false);
        m.put("collector_auth_failed", false);
        m.put("dns_degradation", false);
        m.put("network_partition_loss", false);
        m.put("container_node_drain", false);
        m.put("rds_throttle", false);
        m.put("mq_backpressure", false);
        m.put("cosmos_429_throttle", false);
        m.put("graph_widened", false);
        m.put("shared_dependency_injected", false);
        m.put("redis_latency_ms", 32);
        m.put("ai_drift_score", 0.04);
        return m;
    }

    private void assertSandboxWritable(PortalContextService.ResolvedContext ctx) {
        if (!contextService.isSandboxFlushEnabled()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "SANDBOX_FLUSH_DISABLED: Sandbox mutations are disabled.");
        }
        if (isProductionEnvironment(ctx.activeEnvironment())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "PRODUCTION_FLUSH_FORBIDDEN: Cannot seed or purge sample data in a PRODUCTION environment.");
        }
    }

    private static boolean isProductionEnvironment(Map<String, Object> env) {
        if (env == null) return false;
        if (Boolean.TRUE.equals(env.get("production"))) return true;
        String kind = String.valueOf(env.getOrDefault("envClass", env.getOrDefault("kind", ""))).toUpperCase(Locale.ROOT);
        return "PRODUCTION".equals(kind) || "REGULATED".equals(kind);
    }

    private void syncChaosWorkbench(String path, Map<String, Object> payload) {
        if (chaosWorkbenchUrl == null || chaosWorkbenchUrl.isBlank()) return;
        try {
            RestClient.builder().baseUrl(chaosWorkbenchUrl.trim()).build()
                    .post().uri(path).contentType(MediaType.APPLICATION_JSON).body(payload)
                    .retrieve().toBodilessEntity();
        } catch (Exception ignored) {
            // Chaos Workbench sync is optional; UACRF remains fully functional standalone
        }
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
                    "assessments", edge.getList("/v1/assessments" + qs, Map.class),
                    "samples", SandboxSampleCatalog.listMetadata()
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
                    "services", edge.getList("/v1/services" + qs, Map.class),
                    "sandboxFaults", !contextService.isSandboxFlushEnabled() || isProductionEnvironment(ctx.activeEnvironment())
                            ? Map.of("enabled", false, "faults", defaultSandboxFaults())
                            : readChaosFaults()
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

    private static Map<String, Object> toBootstrapMap(PortalContextService.ResolvedContext ctx) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tenantId", ctx.tenantId());
        out.put("environmentId", ctx.environmentId());
        out.put("actorId", ctx.actorId());
        out.put("actorName", ctx.actorName());
        out.put("oidcAuthenticated", ctx.oidcAuthenticated());
        out.put("oidcEnabled", ctx.oidcEnabled());
        out.put("oidcRoles", ctx.oidcRoles());
        out.put("sandboxFlushEnabled", ctx.sandboxFlushEnabled());
        out.put("environments", ctx.environments());
        out.put("activeEnvironment", ctx.activeEnvironment());
        out.put("actors", ctx.actors());
        return out;
    }
}
