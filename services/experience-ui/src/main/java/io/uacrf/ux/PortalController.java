package io.uacrf.ux;

import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Controller
public class PortalController {

    private final UacrfEdgeClient edge;
    private final UUID defaultTenantId;
    private final UUID defaultEnvId;
    private final boolean oidcEnabled;
    private final boolean sandboxFlushEnabled;
    private final ScheduledExecutorService sseScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ux01-sse-heartbeat");
        t.setDaemon(true);
        return t;
    });

    private static final UUID DEFAULT_ACTOR_ID = UUID.fromString("33333333-3333-7333-8333-333333333303");

    public PortalController(UacrfEdgeClient edge, UUID defaultTenantId, UUID defaultEnvId) {
        this(edge, defaultTenantId, defaultEnvId, false, false);
    }

    public PortalController(UacrfEdgeClient edge, UUID defaultTenantId, UUID defaultEnvId, boolean oidcEnabled) {
        this(edge, defaultTenantId, defaultEnvId, oidcEnabled, false);
    }

    @Autowired
    public PortalController(
            UacrfEdgeClient edge,
            @Value("${uacrf.ux.default-tenant-id}") UUID defaultTenantId,
            @Value("${uacrf.ux.default-environment-id}") UUID defaultEnvId,
            @Value("${uacrf.ux.security.oidc-enabled:false}") boolean oidcEnabled,
            @Value("${uacrf.sandbox.flush-enabled:false}") boolean sandboxFlushEnabled) {
        this.edge = edge;
        this.defaultTenantId = defaultTenantId;
        this.defaultEnvId = defaultEnvId;
        this.oidcEnabled = oidcEnabled;
        this.sandboxFlushEnabled = sandboxFlushEnabled;
    }

    @ModelAttribute
    public void populateContext(Model model, HttpSession session) {
        UUID tenantId = (UUID) session.getAttribute("tenantId");
        UUID envId = (UUID) session.getAttribute("environmentId");
        UUID actorId = (UUID) session.getAttribute("actorId");
        String actorName = (String) session.getAttribute("actorName");
        boolean oidcAuthenticated = false;
        List<String> oidcRoles = List.of();

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof OAuth2AuthenticationToken oauthAuth && oauthAuth.getPrincipal() instanceof OAuth2User oauthUser) {
            oidcAuthenticated = true;
            Map<String, Object> attrs = oauthUser.getAttributes();
            tenantId = firstUuidClaim(attrs, "tenant_id", "tenant", tenantId != null ? tenantId : defaultTenantId);
            envId = firstUuidClaim(attrs, "environment_id", "environment", envId != null ? envId : defaultEnvId);
            actorId = resolveOidcActorId(attrs, oauthAuth.getName());
            actorName = firstTextClaim(attrs, List.of("name", "preferred_username", "email"), oauthAuth.getName());
            Object rolesClaim = attrs.get("roles");
            if (rolesClaim instanceof List<?> list) {
                oidcRoles = list.stream().map(String::valueOf).toList();
            }
        }

        if (tenantId == null) tenantId = defaultTenantId;
        if (envId == null) envId = defaultEnvId;

        var environments = edge.getList("/v1/tenants/" + tenantId + "/environments", Map.class);
        UUID selectedEnvId = envId;
        Map<String, Object> currentEnvironment = environments.stream()
                .filter(e -> selectedEnvId.toString().equals(String.valueOf(e.get("environmentId"))))
                .findFirst()
                .orElse(Map.of(
                        "environmentId", selectedEnvId.toString(),
                        "slug", "nonproduction",
                        "name", "Nonproduction Lab",
                        "envClass", "STAGING",
                        "production", false,
                        "authorityTier", "RECOMMEND"
                ));
        boolean isProductionEnv = Boolean.TRUE.equals(currentEnvironment.get("production"));

        var principals = edge.getList("/v1/principals?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        if (!oidcAuthenticated && !principals.isEmpty()) {
            UUID currentActor = actorId;
            boolean actorInEnv = currentActor != null && principals.stream()
                    .anyMatch(p -> currentActor.toString().equals(String.valueOf(p.get("principalId"))));
            if (!actorInEnv) {
                var preferred = principals.stream()
                        .filter(p -> String.valueOf(p.getOrDefault("displayName", "")).contains("Maya"))
                        .findFirst()
                        .orElse(principals.getFirst());
                try {
                    actorId = UUID.fromString(String.valueOf(preferred.get("principalId")));
                    actorName = String.valueOf(preferred.getOrDefault("displayName", "Platform Operator"));
                } catch (IllegalArgumentException ignored) {
                    // Fallback cleanly to default actor
                }
            }
        }

        if (actorId == null) {
            actorId = DEFAULT_ACTOR_ID;
            actorName = "Maya Chen (Owner)";
        }
        model.addAttribute("tenantId", tenantId);
        model.addAttribute("environmentId", envId);
        model.addAttribute("environments", environments);
        model.addAttribute("currentEnvironment", currentEnvironment);
        model.addAttribute("isProductionEnv", isProductionEnv);
        model.addAttribute("sandboxFlushEnabled", sandboxFlushEnabled);
        model.addAttribute("actorId", actorId);
        model.addAttribute("actorName", actorName);
        model.addAttribute("oidcEnabled", oidcEnabled);
        model.addAttribute("oidcAuthenticated", oidcAuthenticated);
        model.addAttribute("oidcRoles", oidcRoles);
        model.addAttribute("principals", principals);
    }

    @PostMapping("/context/environment")
    public String switchEnvironment(@RequestParam UUID environmentId,
                                    @RequestHeader(value = "Referer", required = false) String referer,
                                    HttpSession session,
                                    RedirectAttributes ra) {
        session.setAttribute("environmentId", environmentId);
        session.removeAttribute("actorId");
        session.removeAttribute("actorName");
        ra.addFlashAttribute("flashSuccess", "Switched active environment workspace.");
        return "redirect:" + safeRedirectTarget(referer, "/");
    }

    @PostMapping("/environments")
    public String createEnvironment(@ModelAttribute("tenantId") UUID tenantId,
                                    @ModelAttribute("actorId") UUID actorId,
                                    @RequestParam String name,
                                    @RequestParam(required = false) String slug,
                                    @RequestParam(defaultValue = "STAGING") String envClass,
                                    HttpSession session,
                                    RedirectAttributes ra) {
        try {
            String computedSlug = (slug != null && !slug.isBlank()) ? slug : name;
            var created = edge.postJson("/v1/tenants/" + tenantId + "/environments", actorId, null, Map.of(
                    "slug", computedSlug,
                    "name", name.trim(),
                    "envClass", envClass
            ));
            if (created != null && created.get("environmentId") != null) {
                session.setAttribute("environmentId", UUID.fromString(String.valueOf(created.get("environmentId"))));
                session.removeAttribute("actorId");
                session.removeAttribute("actorName");
            }
            ra.addFlashAttribute("flashSuccess",
                    "Created clean environment [" + name.trim() + "] (" + envClass + "). Complete setup steps below or connect live clouds.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", "Failed to create environment: " + ex.getResponseBodyAsString());
        }
        return "redirect:/setup";
    }

    private static String safeRedirectTarget(String referer, String fallback) {
        if (referer == null || referer.isBlank()) {
            return fallback;
        }
        try {
            var uri = java.net.URI.create(referer);
            String path = uri.getRawPath();
            if (path == null || path.isBlank() || path.startsWith("//")) {
                return fallback;
            }
            return uri.getRawQuery() != null ? path + "?" + uri.getRawQuery() : path;
        } catch (IllegalArgumentException ex) {
            return fallback;
        }
    }

    @PostMapping("/context/actor")
    public String switchActor(@RequestParam UUID actorId, @RequestParam String actorName,
                              @RequestHeader(value = "Referer", required = false) String referer,
                              HttpSession session) {
        if (oidcEnabled || SecurityContextHolder.getContext().getAuthentication() instanceof OAuth2AuthenticationToken) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "OIDC_MANAGED_IDENTITY: Dev actor switcher is disabled when Keycloak/OIDC authentication is active."
            );
        }
        session.setAttribute("actorId", actorId);
        session.setAttribute("actorName", actorName);
        return "redirect:" + (referer != null ? referer : "/");
    }

    private static UUID firstUuidClaim(Map<String, Object> attrs, String primaryKey, String fallbackKey, UUID fallback) {
        Object raw = attrs.get(primaryKey);
        if (raw == null || String.valueOf(raw).isBlank()) {
            raw = attrs.get(fallbackKey);
        }
        if (raw != null && !String.valueOf(raw).isBlank()) {
            try {
                return UUID.fromString(String.valueOf(raw).trim());
            } catch (IllegalArgumentException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static UUID resolveOidcActorId(Map<String, Object> attrs, String principalName) {
        Object rawActor = attrs.get("uacrf_actor_id");
        if (rawActor != null && !String.valueOf(rawActor).isBlank()) {
            try {
                return UUID.fromString(String.valueOf(rawActor).trim());
            } catch (IllegalArgumentException ignored) {
                // Fall through to sub claim / nameUUID
            }
        }
        String subject = firstTextClaim(attrs, List.of("sub", "preferred_username"), principalName);
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException ex) {
            return UUID.nameUUIDFromBytes(subject.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String firstTextClaim(Map<String, Object> attrs, List<String> keys, String fallback) {
        for (String key : keys) {
            Object val = attrs.get(key);
            if (val != null && !String.valueOf(val).isBlank()) {
                return String.valueOf(val).trim();
            }
        }
        return fallback;
    }

    @GetMapping("/")
    public String overview(Model model, @ModelAttribute("tenantId") UUID tenantId,
                           @ModelAttribute("environmentId") UUID envId) {
        var journeys = edge.getList("/v1/customer-journeys?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        var services = edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        var agents = edge.getList("/v1/agent-workloads?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        var resources = edge.getList("/v1/shared-resources?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        model.addAttribute("activeNav", "overview");
        model.addAttribute("journeys", journeys);
        model.addAttribute("services", services);
        model.addAttribute("agents", agents);
        model.addAttribute("resources", resources);
        return "overview";
    }

    @GetMapping("/journeys")
    public String journeys(Model model, @ModelAttribute("tenantId") UUID tenantId,
                           @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "journeys");
        model.addAttribute("journeys", edge.getList("/v1/customer-journeys?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("owners", edge.getList("/v1/owner-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "journeys";
    }

    @PostMapping("/journeys")
    public String createJourney(@ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                @RequestParam String name,
                                @RequestParam String purpose,
                                @RequestParam UUID ownerId,
                                @RequestParam(defaultValue = "24x7") String operatingWindow,
                                RedirectAttributes ra) {
        try {
            edge.postJson("/v1/customer-journeys", actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "name", name,
                    "purpose", purpose,
                    "ownerId", ownerId,
                    "operatingWindow", operatingWindow
            ));
            ra.addFlashAttribute("flashSuccess", "Customer journey registered.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", "Failed to register journey: " + ex.getResponseBodyAsString());
        }
        return "redirect:/journeys";
    }

    @GetMapping("/journeys/{journeyId}")
    public String journeyDetail(@PathVariable UUID journeyId, Model model,
                                @ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "journeys");
        try {
            model.addAttribute("detail", edge.getObject(
                    "/v1/customer-journeys/" + journeyId + "?tenantId=" + tenantId + "&environmentId=" + envId));
        } catch (Exception ex) {
            model.addAttribute("loadError", "Journey could not be loaded from Catalog API.");
        }
        model.addAttribute("services", edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("agents", edge.getList("/v1/agent-workloads?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "journey-detail";
    }

    @PostMapping("/journeys/{journeyId}/steps")
    public String addStep(@PathVariable UUID journeyId,
                          @ModelAttribute("tenantId") UUID tenantId,
                          @ModelAttribute("environmentId") UUID envId,
                          @ModelAttribute("actorId") UUID actorId,
                          @RequestParam int sequenceNum,
                          @RequestParam String name,
                          @RequestParam String successCondition,
                          @RequestParam(defaultValue = "30") int timeoutSeconds,
                          RedirectAttributes ra) {
        try {
            edge.postJson("/v1/customer-journeys/" + journeyId + "/steps", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId, "sequenceNum", sequenceNum,
                    "name", name, "successCondition", successCondition,
                    "timeoutSeconds", timeoutSeconds, "failureBehavior", "DEGRADE"
            ));
            ra.addFlashAttribute("flashSuccess", "Ordered step added.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/journeys/" + journeyId;
    }

    @PostMapping("/journeys/{journeyId}/steps/reorder")
    public String reorderSteps(@PathVariable UUID journeyId,
                               @ModelAttribute("tenantId") UUID tenantId,
                               @ModelAttribute("environmentId") UUID envId,
                               @ModelAttribute("actorId") UUID actorId,
                               @RequestParam String stepOrder,
                               RedirectAttributes ra) {
        try {
            List<UUID> stepIds = Arrays.stream(stepOrder.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(UUID::fromString)
                    .toList();
            if (!stepIds.isEmpty()) {
                edge.postJson("/v1/customer-journeys/" + journeyId + "/steps:reorder", actorId, null, Map.of(
                        "tenantId", tenantId, "environmentId", envId, "stepIds", stepIds
                ));
                ra.addFlashAttribute("flashSuccess", "Journey step order updated.");
            }
        } catch (Exception ex) {
            ra.addFlashAttribute("flashError", "Unable to reorder steps: " + ex.getMessage());
        }
        return "redirect:/journeys/" + journeyId;
    }

    @PostMapping("/journeys/{journeyId}/capabilities")
    public String linkCapability(@PathVariable UUID journeyId,
                                 @ModelAttribute("tenantId") UUID tenantId,
                                 @ModelAttribute("environmentId") UUID envId,
                                 @ModelAttribute("actorId") UUID actorId,
                                 @RequestParam(required = false) UUID stepId,
                                 @RequestParam String capabilityKind,
                                 @RequestParam UUID targetId,
                                 @RequestParam String participationCriticality,
                                 @RequestParam String rationale,
                                 RedirectAttributes ra) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", envId);
            if (stepId != null) body.put("stepId", stepId);
            body.put("capabilityKind", capabilityKind);
            body.put("targetId", targetId);
            body.put("participationCriticality", participationCriticality);
            body.put("rationale", rationale);
            edge.postJson("/v1/customer-journeys/" + journeyId + "/capabilities", actorId, UUID.randomUUID().toString(), body);
            ra.addFlashAttribute("flashSuccess", "Capability linked with owner rationale.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/journeys/" + journeyId;
    }

    @PostMapping("/journeys/{journeyId}/impact-profile")
    public String saveImpactDraft(@PathVariable UUID journeyId,
                                  @ModelAttribute("tenantId") UUID tenantId,
                                  @ModelAttribute("environmentId") UUID envId,
                                  @ModelAttribute("actorId") UUID actorId,
                                  @RequestParam String impactIfUnavailable,
                                  @RequestParam String affectedPopulation,
                                  @RequestParam String criticalityAssessment,
                                  @RequestParam(required = false) BigDecimal businessToleranceValue,
                                  @RequestParam(required = false) String businessToleranceUnit,
                                  @RequestParam(required = false) String businessToleranceBasis,
                                  @RequestParam String rationale,
                                  RedirectAttributes ra) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", envId);
            body.put("impactIfUnavailable", impactIfUnavailable);
            body.put("affectedPopulation", affectedPopulation);
            body.put("criticalityAssessment", criticalityAssessment);
            body.put("businessToleranceValue", businessToleranceValue);
            body.put("businessToleranceUnit", businessToleranceUnit);
            body.put("businessToleranceBasis", businessToleranceBasis);
            body.put("rationale", rationale);
            body.put("dimensions", List.of(Map.of(
                    "dimensionType", "CUSTOMER",
                    "description", impactIfUnavailable,
                    "severity", "P0".equals(criticalityAssessment) ? "CRITICAL" : "HIGH"
            )));
            edge.putJson("/v1/customer-journeys/" + journeyId + "/impact-profile", actorId, body);
            ra.addFlashAttribute("flashSuccess", "Impact profile draft saved.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/journeys/" + journeyId;
    }

    @PostMapping("/journeys/{journeyId}/impact-profiles/{revision}/submit")
    public String submitImpactProfile(@PathVariable UUID journeyId, @PathVariable long revision,
                                      @ModelAttribute("tenantId") UUID tenantId,
                                      @ModelAttribute("environmentId") UUID envId,
                                      @ModelAttribute("actorId") UUID actorId,
                                      RedirectAttributes ra) {
        try {
            edge.postJson("/v1/customer-journeys/" + journeyId + "/impact-profiles/" + revision
                    + ":submit?tenantId=" + tenantId + "&environmentId=" + envId, actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Impact profile revision " + revision + " submitted for independent review.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/journeys/" + journeyId;
    }

    @PostMapping("/journeys/{journeyId}/impact-profiles/{revision}/review")
    public String reviewImpactProfile(@PathVariable UUID journeyId, @PathVariable long revision,
                                      @ModelAttribute("tenantId") UUID tenantId,
                                      @ModelAttribute("environmentId") UUID envId,
                                      @ModelAttribute("actorId") UUID actorId,
                                      @RequestParam String decision,
                                      @RequestParam String reason,
                                      RedirectAttributes ra) {
        try {
            edge.postJson("/v1/customer-journeys/" + journeyId + "/impact-profiles/" + revision + ":review",
                    actorId, null, Map.of("tenantId", tenantId, "environmentId", envId, "decision", decision, "reason", reason));
            ra.addFlashAttribute("flashSuccess", "Impact profile review recorded: " + decision);
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/journeys/" + journeyId;
    }

    @GetMapping("/services")
    public String services(Model model, @ModelAttribute("tenantId") UUID tenantId,
                           @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "services");
        var services = edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        model.addAttribute("services", services);
        model.addAttribute("owners", edge.getList("/v1/owner-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        java.util.Set<String> registeredCanonicalIds = services.stream()
                .map(s -> String.valueOf(s.getOrDefault("canonicalId", "")).trim().toLowerCase(java.util.Locale.ROOT))
                .filter(s -> !s.isBlank())
                .collect(java.util.stream.Collectors.toSet());
        var candidates = edge.getList("/v1/discovery/service-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class)
                .stream()
                .filter(c -> !registeredCanonicalIds.contains(
                        String.valueOf(c.getOrDefault("canonicalId", "")).trim().toLowerCase(java.util.Locale.ROOT)))
                .toList();
        model.addAttribute("serviceCandidates", candidates);
        return "services";
    }

    @PostMapping("/services")
    public String registerService(@ModelAttribute("tenantId") UUID tenantId,
                                  @ModelAttribute("environmentId") UUID envId,
                                  @ModelAttribute("actorId") UUID actorId,
                                  @RequestParam String name,
                                  @RequestParam String domain,
                                  @RequestParam String criticality,
                                  @RequestParam UUID ownerId,
                                  @RequestParam(required = false) String description,
                                  @RequestParam(required = false) String canonicalId,
                                  @RequestParam(required = false) String promoteProvider,
                                  @RequestParam(required = false) String promoteResourceIds,
                                  @RequestHeader(value = "Referer", required = false) String referer,
                                  RedirectAttributes ra) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", envId);
            body.put("name", name);
            body.put("domain", domain);
            body.put("criticality", criticality);
            body.put("ownerId", ownerId);
            body.put("description", description == null ? "" : description);
            if (canonicalId != null && !canonicalId.isBlank()) {
                body.put("canonicalId", canonicalId.trim().toLowerCase(java.util.Locale.ROOT));
            }
            var created = edge.postJson("/v1/services", actorId, UUID.randomUUID().toString(), body);
            String resolvedCanonicalId = created != null && created.get("canonicalId") != null
                    ? String.valueOf(created.get("canonicalId"))
                    : (canonicalId != null ? canonicalId.trim() : "");
            if (promoteResourceIds != null && !promoteResourceIds.isBlank() && !resolvedCanonicalId.isBlank()) {
                String providerTag = (promoteProvider != null && !promoteProvider.isBlank())
                        ? promoteProvider.trim().toUpperCase(java.util.Locale.ROOT) : "CLOUD";
                for (String rawRes : promoteResourceIds.split(",")) {
                    String resId = rawRes.trim();
                    if (!resId.isBlank()) {
                        try {
                            edge.postJson("/v1/provider-aliases", actorId, null, Map.of(
                                    "tenantId", tenantId,
                                    "environmentId", envId,
                                    "serviceCanonicalId", resolvedCanonicalId,
                                    "cloudProvider", providerTag,
                                    "providerResourceId", resId,
                                    "confidence", 1.0,
                                    "sourceSystem", "CATALOG_PROMOTION"
                            ));
                        } catch (Exception ignored) {
                            // Best-effort alias binding (ignore 409 if already aliased)
                        }
                    }
                }
            }
            ra.addFlashAttribute("flashSuccess",
                    (canonicalId != null && !canonicalId.isBlank())
                            ? "Promoted discovered cloud service [" + name + "] (" + resolvedCanonicalId + ") into Catalog."
                            : "Service registered.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:" + safeRedirectTarget(referer, "/services");
    }

    @GetMapping("/agents")
    public String agents(Model model, @ModelAttribute("tenantId") UUID tenantId,
                         @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "agents");
        model.addAttribute("agents", edge.getList("/v1/agent-workloads?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("services", edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("owners", edge.getList("/v1/owner-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "agents";
    }

    @PostMapping("/agents")
    public String registerAgent(@ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                @RequestParam String name,
                                @RequestParam String workloadKind,
                                @RequestParam String intendedPurpose,
                                @RequestParam UUID ownerId,
                                @RequestParam UUID runtimePrincipalId,
                                @RequestParam String criticality,
                                @RequestParam(required = false) UUID parentServiceId,
                                RedirectAttributes ra) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", envId);
            if (parentServiceId != null) body.put("parentServiceId", parentServiceId);
            body.put("name", name);
            body.put("workloadKind", workloadKind);
            body.put("intendedPurpose", intendedPurpose);
            body.put("ownerId", ownerId);
            body.put("runtimePrincipalId", runtimePrincipalId);
            body.put("criticality", criticality);
            edge.postJson("/v1/agent-workloads", actorId, UUID.randomUUID().toString(), body);
            ra.addFlashAttribute("flashSuccess", "Protected agent workload registered.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/agents";
    }

    @GetMapping("/resources")
    public String resources(Model model, @ModelAttribute("tenantId") UUID tenantId,
                            @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "resources");
        model.addAttribute("resources", edge.getList("/v1/shared-resources?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("owners", edge.getList("/v1/owner-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "resources";
    }

    @PostMapping("/resources")
    public String createResource(@ModelAttribute("tenantId") UUID tenantId,
                                 @ModelAttribute("environmentId") UUID envId,
                                 @ModelAttribute("actorId") UUID actorId,
                                 @RequestParam String name,
                                 @RequestParam String assetKind,
                                 @RequestParam String classification,
                                 @RequestParam UUID ownerId,
                                 RedirectAttributes ra) {
        try {
            edge.postJson("/v1/shared-resources", actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId, "environmentId", envId, "name", name,
                    "assetKind", assetKind, "classification", classification, "ownerId", ownerId
            ));
            ra.addFlashAttribute("flashSuccess", "Shared resource registered.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/resources";
    }

    @GetMapping("/settings/access")
    public String accessSettings(@RequestParam(defaultValue = "people") String tab,
                                 Model model, @ModelAttribute("tenantId") UUID tenantId,
                                 @ModelAttribute("environmentId") UUID envId,
                                 @RequestParam(required = false) String acceptInvite) {
        model.addAttribute("activeNav", "settings");
        model.addAttribute("accessTab", tab);
        model.addAttribute("memberships", edge.getList("/v1/memberships?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("invites", edge.getList("/v1/invites?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("acceptInviteToken", acceptInvite);
        return "access";
    }

    @GetMapping("/settings/roles")
    public String rolesAlias(Model model, @ModelAttribute("tenantId") UUID tenantId,
                             @ModelAttribute("environmentId") UUID envId) {
        return accessSettings("roles", model, tenantId, envId, null);
    }

    @GetMapping("/settings/audit")
    public String auditAlias(Model model, @ModelAttribute("tenantId") UUID tenantId,
                             @ModelAttribute("environmentId") UUID envId) {
        return accessSettings("audit", model, tenantId, envId, null);
    }

    @PostMapping("/settings/access/invites")
    public String createAccessInvite(@ModelAttribute("tenantId") UUID tenantId,
                                     @ModelAttribute("environmentId") UUID envId,
                                     @ModelAttribute("actorId") UUID actorId,
                                     @RequestParam(defaultValue = "TEAMMATE") String inviteKind,
                                     @RequestParam String email,
                                     @RequestParam String displayName,
                                     @RequestParam(defaultValue = "RESILIENCE_OPERATOR") String suggestedRole,
                                     RedirectAttributes ra) {
        try {
            var created = edge.postJson("/v1/invites", actorId, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "inviteKind", inviteKind,
                    "email", email,
                    "displayName", displayName,
                    "suggestedRole", suggestedRole
            ));
            ra.addFlashAttribute("flashSuccess",
                    "Invite created (" + inviteKind + "). One-time accept link: " + created.getOrDefault("acceptPath", ""));
            ra.addFlashAttribute("lastCreatedInviteToken", created.getOrDefault("oneTimeToken", ""));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/access";
    }

    @PostMapping("/settings/access/invites/accept")
    public String acceptAccessInvite(@RequestParam String token, RedirectAttributes ra) {
        try {
            var principal = edge.postJson("/v1/invites/accept", null, null, Map.of("token", token));
            ra.addFlashAttribute("flashSuccess", "Accepted invite and admitted principal: " + principal.getOrDefault("displayName", ""));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/access";
    }

    @PostMapping("/settings/access/invites/{inviteId}/revoke")
    public String revokeAccessInvite(@PathVariable UUID inviteId,
                                     @ModelAttribute("tenantId") UUID tenantId,
                                     @ModelAttribute("environmentId") UUID envId,
                                     @ModelAttribute("actorId") UUID actorId,
                                     RedirectAttributes ra) {
        try {
            edge.postJson("/v1/invites/" + inviteId + ":revoke?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Invite revoked.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/access";
    }

    @PostMapping("/settings/access/decisions")
    public String createGrantDecision(@ModelAttribute("tenantId") UUID tenantId,
                                      @ModelAttribute("environmentId") UUID envId,
                                      @ModelAttribute("actorId") UUID actorId,
                                      @RequestParam UUID targetPrincipalId,
                                      @RequestParam String capability,
                                      @RequestParam(defaultValue = "GLOBAL") String serviceScope,
                                      @RequestParam String rationale,
                                      RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/grants/decisions", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "targetPrincipalId", targetPrincipalId, "capability", capability,
                    "serviceScope", serviceScope, "decision", "APPROVE",
                    "rationale", rationale,
                    "expiresAt", Instant.now().plus(15, ChronoUnit.MINUTES).toString()
            ));
            ra.addFlashAttribute("flashSuccess", "Approval decision recorded. Grant Decision ID: " + res.get("grantDecisionId"));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/access";
    }

    @PostMapping("/settings/access/memberships")
    public String createMembership(@ModelAttribute("tenantId") UUID tenantId,
                                   @ModelAttribute("environmentId") UUID envId,
                                   @ModelAttribute("actorId") UUID actorId,
                                   @RequestParam UUID principalId,
                                   @RequestParam String capability,
                                   @RequestParam(defaultValue = "GLOBAL") String serviceScope,
                                   @RequestParam UUID grantDecisionId,
                                   RedirectAttributes ra) {
        try {
            edge.postJson("/v1/memberships", actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "principalId", principalId, "capability", capability,
                    "serviceScope", serviceScope, "grantDecisionId", grantDecisionId,
                    "expiresAt", Instant.now().plus(30, ChronoUnit.DAYS).toString()
            ));
            ra.addFlashAttribute("flashSuccess", "Membership granted from independent approval.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/access";
    }

    @GetMapping("/dependencies")
    public String dependencies(Model model,
                               @ModelAttribute("tenantId") UUID tenantId,
                               @ModelAttribute("environmentId") UUID envId,
                               @RequestParam(defaultValue = "") String focus,
                               @RequestParam(defaultValue = "2") int depth,
                               @RequestParam(defaultValue = "true") boolean includeUncertain) {
        model.addAttribute("activeNav", "dependencies");
        model.addAttribute("focus", focus);
        model.addAttribute("depth", depth);
        model.addAttribute("includeUncertain", includeUncertain);
        model.addAttribute("services", edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        var graph = edge.getObjectOrEmpty(
                "/v1/graph/dependencies?tenantId=" + tenantId + "&environmentId=" + envId
                        + "&focusCanonicalId=" + focus + "&depth=" + depth + "&includeUncertain=" + includeUncertain);
        model.addAttribute("graph", graph);
        return "dependencies";
    }

    @PostMapping("/dependencies/edges/{edgeId}/confirm")
    public String confirmEdge(@PathVariable UUID edgeId,
                              @ModelAttribute("tenantId") UUID tenantId,
                              @ModelAttribute("environmentId") UUID envId,
                              @ModelAttribute("actorId") UUID actorId,
                              RedirectAttributes ra) {
        try {
            edge.postJson("/v1/graph/edges/" + edgeId + "/confirm?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Dependency edge owner-confirmed and promoted to CONFIRMED.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/dependencies";
    }

    @GetMapping("/ai-dependencies")
    public String aiDependencies(Model model,
                                 @ModelAttribute("tenantId") UUID tenantId,
                                 @ModelAttribute("environmentId") UUID envId,
                                 @RequestParam(defaultValue = "urn:uacrf:svc:payment") String serviceCanonicalId) {
        model.addAttribute("activeNav", "ai-dependencies");
        model.addAttribute("serviceCanonicalId", serviceCanonicalId);
        model.addAttribute("graph", edge.getObjectOrEmpty(
                "/v1/graph/ai-lineage?tenantId=" + tenantId + "&environmentId=" + envId + "&serviceCanonicalId=" + serviceCanonicalId));
        model.addAttribute("aspects", edge.getList(
                "/v1/evidence/ai-dependencies?tenantId=" + tenantId + "&environmentId=" + envId + "&serviceCanonicalId=" + serviceCanonicalId,
                Map.class));
        return "ai-dependencies";
    }

    @PostMapping("/ai-dependencies/aspects")
    public String qualifyAiAspect(@ModelAttribute("tenantId") UUID tenantId,
                                  @ModelAttribute("environmentId") UUID envId,
                                  @ModelAttribute("actorId") UUID actorId,
                                  @RequestParam String serviceCanonicalId,
                                  @RequestParam String aspectKey,
                                  @RequestParam String currentValue,
                                  @RequestParam(defaultValue = "EMPIRICAL_TEST") String sourceKind,
                                  RedirectAttributes ra) {
        try {
            edge.postJson("/v1/evidence/ai-dependencies", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "serviceCanonicalId", serviceCanonicalId,
                    "aspectKey", aspectKey, "currentValue", currentValue, "sourceKind", sourceKind
            ));
            ra.addFlashAttribute("flashSuccess", "AI dependency evidence updated for " + aspectKey + ".");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/ai-dependencies?serviceCanonicalId=" + serviceCanonicalId;
    }

    @GetMapping("/evidence")
    public String evidence(Model model,
                           @ModelAttribute("tenantId") UUID tenantId,
                           @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "evidence");
        model.addAttribute("evidenceMode", "record");
        var packages = edge.getList("/v1/evidence/packages?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        model.addAttribute("packages", packages);
        model.addAttribute("activePackage", packages.isEmpty() ? Map.of() : packages.getFirst());
        return "evidence";
    }

    @GetMapping("/evidence/quality")
    public String evidenceQuality(Model model,
                                  @ModelAttribute("tenantId") UUID tenantId,
                                  @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "evidence");
        model.addAttribute("evidenceMode", "quality");
        var packages = edge.getList("/v1/evidence/packages?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        model.addAttribute("packages", packages);
        model.addAttribute("activePackage", packages.isEmpty() ? Map.of() : packages.getFirst());
        return "evidence";
    }

    @PostMapping("/evidence/packages/{packageId}/items")
    public String submitEvidenceItem(@PathVariable UUID packageId,
                                     @ModelAttribute("tenantId") UUID tenantId,
                                     @ModelAttribute("environmentId") UUID envId,
                                     @ModelAttribute("actorId") UUID actorId,
                                     @RequestParam String itemKey,
                                     @RequestParam String sourceKind,
                                     @RequestParam String detailNote,
                                     @RequestParam String graphRevision,
                                     RedirectAttributes ra) {
        try {
            edge.postJson("/v1/evidence/packages/" + packageId + "/items", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "itemKey", itemKey, "sourceKind", sourceKind,
                    "detailNote", detailNote, "graphRevision", graphRevision,
                    "ttlSeconds", 3600,
                    "rawPayload", Map.of("submittedBy", actorId.toString(), "detail", detailNote)
            ));
            ra.addFlashAttribute("flashSuccess", "Evidence qualified and stored cleanly with WORM lock.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/evidence";
    }

    @GetMapping("/settings/connections")
    public String connections(Model model,
                              @ModelAttribute("tenantId") UUID tenantId,
                              @ModelAttribute("environmentId") UUID envId,
                              @RequestParam(defaultValue = "AWS") String packProvider) {
        model.addAttribute("activeNav", "connections");
        model.addAttribute("connections", edge.getList("/v1/connections?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("observations", edge.getList("/v1/telemetry/events?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("inventoryProfiles", edge.getList("/v1/inventory/profiles", Map.class));
        model.addAttribute("streamPolicy", edge.getObjectOrEmpty(
                "/v1/telemetry/stream-policy?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("serviceCandidates", edge.getList(
                "/v1/discovery/service-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("packProvider", packProvider);
        model.addAttribute("onboardingPack", edge.getObjectOrEmpty(
                "/v1/connections/onboarding-pack?provider=" + packProvider + "&tenantId=" + tenantId));
        return "connections";
    }

    @PostMapping("/settings/connections/{connectionId}/verify")
    public String verifyCloudConnection(@PathVariable UUID connectionId,
                                        @ModelAttribute("tenantId") UUID tenantId,
                                        @ModelAttribute("environmentId") UUID envId,
                                        @ModelAttribute("actorId") UUID actorId,
                                        RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/connections/" + connectionId + "/verify?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            if (Boolean.TRUE.equals(res.get("verified"))) {
                ra.addFlashAttribute("flashSuccess", res.getOrDefault("summary", "Verified read-only permissions.")
                        + " (" + res.getOrDefault("latencyMs", 1) + " ms)");
            } else {
                ra.addFlashAttribute("flashError", String.valueOf(res.getOrDefault("summary", "Verification failed.")));
            }
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/connections";
    }

    @PostMapping("/settings/connections/stream-policy")
    public String updateStreamPolicy(@ModelAttribute("tenantId") UUID tenantId,
                                     @ModelAttribute("environmentId") UUID envId,
                                     @ModelAttribute("actorName") String actorName,
                                     @RequestParam boolean continuousEnabled,
                                     @RequestParam(defaultValue = "60") int pollIntervalSeconds,
                                     @RequestParam(defaultValue = "GCP,AWS,AZURE,OCI") String enabledProviders,
                                     RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/telemetry/stream-policy", null, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "continuousEnabled", continuousEnabled,
                    "otelIngestEnabled", continuousEnabled,
                    "pollIntervalSeconds", pollIntervalSeconds,
                    "enabledProviders", enabledProviders,
                    "updatedBy", actorName != null ? actorName : "Operator"
            ));
            ra.addFlashAttribute("flashSuccess",
                    "Telemetry streaming mode set to " + res.getOrDefault("streamMode", continuousEnabled ? "CONTINUOUS_STREAM" : "ON_DEMAND_ONLY")
                            + " (interval " + res.getOrDefault("pollIntervalSeconds", pollIntervalSeconds) + "s).");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/connections";
    }

    @PostMapping("/settings/connections/stream-policy/tick")
    public String triggerStreamTick(@ModelAttribute("tenantId") UUID tenantId,
                                    @ModelAttribute("environmentId") UUID envId,
                                    @RequestParam(defaultValue = "false") boolean force,
                                    RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/telemetry/stream-policy/tick?tenantId=" + tenantId
                    + "&environmentId=" + envId + "&force=" + force, null, null, Map.of());
            ra.addFlashAttribute("flashSuccess", String.valueOf(res.getOrDefault("summary", "Stream cycle processed.")));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/connections";
    }

    @PostMapping("/settings/connections/sample-scenario")
    public String loadSampleScenario(@ModelAttribute("tenantId") UUID tenantId,
                                     @ModelAttribute("environmentId") UUID envId,
                                     @ModelAttribute("actorId") UUID actorId,
                                     @ModelAttribute("isProductionEnv") boolean isProductionEnv,
                                     @RequestHeader(value = "Referer", required = false) String referer,
                                     RedirectAttributes ra) {
        if (isProductionEnv) {
            ra.addFlashAttribute("flashError",
                    "Blocked: SAMPLE_LOCAL fixtures cannot be loaded into a PRODUCTION / REGULATED environment. Switch to Nonproduction Lab or create a DEV/STAGING environment first.");
            return "redirect:" + safeRedirectTarget(referer, "/settings/connections");
        }
        try {
            var res = edge.postJson("/v1/telemetry/sample-scenario", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId, "scenarioKey", "checkout-defective-deployment-v43"
            ));
            ra.addFlashAttribute("flashSuccess",
                    "Loaded SAMPLE_LOCAL fixture (" + res.get("observationsCreated") + " observations, "
                            + res.get("edgesDiscovered") + " graph edges).");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:" + safeRedirectTarget(referer, "/settings/connections");
    }

    @PostMapping("/settings/connections/flush-sandbox")
    public String flushSandboxEnvironment(@ModelAttribute("tenantId") UUID tenantId,
                                          @ModelAttribute("environmentId") UUID envId,
                                          @ModelAttribute("actorId") UUID actorId,
                                          @ModelAttribute("isProductionEnv") boolean isProductionEnv,
                                          @RequestHeader(value = "Referer", required = false) String referer,
                                          RedirectAttributes ra) {
        if (isProductionEnv) {
            ra.addFlashAttribute("flashError", "Refused: PRODUCTION or REGULATED environments cannot be flushed.");
            return "redirect:" + safeRedirectTarget(referer, "/settings/connections");
        }
        try {
            var res = edge.postJson("/v1/environments/" + envId + ":flush?tenantId=" + tenantId, actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess",
                    "Sandbox flushed cleanly (" + res.getOrDefault("totalDeletedRows", 0)
                            + " operational rows cleared across services + Neo4j subgraph detached). Workspace is now clean.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", "Sandbox flush blocked/failed: " + ex.getResponseBodyAsString());
        }
        return "redirect:" + safeRedirectTarget(referer, "/settings/connections");
    }

    @GetMapping("/setup")
    public String setupWizard(Model model,
                              @ModelAttribute("tenantId") UUID tenantId,
                              @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "setup");
        model.addAttribute("sectorTemplates", edge.getList("/v1/sectors/templates", Map.class));
        model.addAttribute("sectorProfile", edge.getObjectOrEmpty("/v1/sectors/profile?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("connections", edge.getList("/v1/connections?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("inventoryProfiles", edge.getList("/v1/inventory/profiles", Map.class));
        model.addAttribute("services", edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("journeys", edge.getList("/v1/customer-journeys?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("owners", edge.getList("/v1/owner-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("assessments", edge.getList("/v1/assessments?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("policyStatus", edge.getObjectOrEmpty("/v1/policy/status"));
        return "setup";
    }

    @PostMapping("/signup/tenant")
    public String signupOrganization(@RequestParam String organizationName,
                                     @RequestParam String adminName,
                                     @RequestParam String adminEmail,
                                     @RequestParam(required = false) String approverName,
                                     @RequestParam(required = false) String approverEmail,
                                     HttpSession session,
                                     RedirectAttributes ra) {
        try {
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("organizationName", organizationName);
            body.put("adminName", adminName);
            body.put("adminEmail", adminEmail);
            body.put("approverName", approverName != null ? approverName : "");
            body.put("approverEmail", approverEmail != null ? approverEmail : "");
            var created = edge.postJson("/v1/tenants/signup", null, null, body);
            if (created != null && created.get("tenantId") != null && created.get("sandboxEnvironmentId") != null) {
                session.setAttribute("tenantId", UUID.fromString(String.valueOf(created.get("tenantId"))));
                session.setAttribute("environmentId", UUID.fromString(String.valueOf(created.get("sandboxEnvironmentId"))));
                session.removeAttribute("actorId");
                session.removeAttribute("actorName");
            }
            ra.addFlashAttribute("flashSuccess",
                    "Provisioned new isolated SaaS org [" + created.getOrDefault("organizationName", organizationName)
                            + "] with Sandbox + Production boundaries & dual approvers.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", "Org signup failed: " + ex.getResponseBodyAsString());
        }
        return "redirect:/setup";
    }

    @PostMapping("/signup/reset-default-tenant")
    public String resetToDefaultOrganization(HttpSession session, RedirectAttributes ra) {
        session.removeAttribute("tenantId");
        session.removeAttribute("environmentId");
        session.removeAttribute("actorId");
        session.removeAttribute("actorName");
        ra.addFlashAttribute("flashSuccess", "Returned workspace session to default reference organization.");
        return "redirect:/setup";
    }

    @PostMapping("/setup/journey")
    public String setupCreateJourney(@ModelAttribute("tenantId") UUID tenantId,
                                     @ModelAttribute("environmentId") UUID envId,
                                     @ModelAttribute("actorId") UUID actorId,
                                     @RequestParam String journeyName,
                                     @RequestParam(defaultValue = "Critical business customer workflow") String purpose,
                                     @RequestParam UUID ownerId,
                                     @RequestParam(required = false) List<UUID> serviceIds,
                                     @RequestParam(defaultValue = "99.5") BigDecimal availabilitySloPct,
                                     RedirectAttributes ra) {
        try {
            var created = edge.postJson("/v1/customer-journeys", actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "name", journeyName.trim(),
                    "purpose", purpose.trim(),
                    "ownerId", ownerId,
                    "operatingWindow", "24x7"
            ));
            UUID journeyId = UUID.fromString(String.valueOf(created.get("journeyId")));
            if (serviceIds != null && !serviceIds.isEmpty()) {
                for (UUID svcId : serviceIds) {
                    edge.postJson("/v1/customer-journeys/" + journeyId + "/capabilities", actorId, null, Map.of(
                            "tenantId", tenantId,
                            "environmentId", envId,
                            "capabilityKind", "SERVICE",
                            "targetId", svcId,
                            "participationCriticality", "REQUIRED",
                            "rationale", "Linked via Setup Wizard"
                    ));
                    edge.postJson("/v1/objectives", actorId, UUID.randomUUID().toString(), Map.of(
                            "tenantId", tenantId,
                            "environmentId", envId,
                            "subjectCanonicalId", "urn:uacrf:svc:" + svcId,
                            "objectiveName", journeyName.trim() + " Availability SLO",
                            "sliMetricName", "http.server.success_rate_pct",
                            "targetValue", availabilitySloPct,
                            "comparator", "GTE",
                            "evaluationWindowMinutes", 15,
                            "rtoTargetMinutes", 15,
                            "rpoTargetMinutes", 5
                    ));
                }
            }
            ra.addFlashAttribute("flashSuccess",
                    "Setup Step 3 completed: created journey [" + journeyName.trim() + "] with starter SLOs.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", "Wizard Journey creation failed: " + ex.getResponseBodyAsString());
        }
        return "redirect:/setup";
    }

    @PostMapping("/setup/baseline-assess")
    public String setupRunBaselineAssessment(@ModelAttribute("tenantId") UUID tenantId,
                                             @ModelAttribute("environmentId") UUID envId,
                                             @ModelAttribute("actorId") UUID actorId,
                                             @RequestParam(required = false) UUID journeyId,
                                             RedirectAttributes ra) {
        try {
            if (journeyId != null) {
                edge.postJson("/v1/assessments/run", actorId, UUID.randomUUID().toString(), Map.of(
                        "tenantId", tenantId,
                        "environmentId", envId,
                        "journeyId", journeyId
                ));
                ra.addFlashAttribute("flashSuccess", "Baseline P5 shared-fate & P1 sealed resilience assessment completed.");
            } else {
                ra.addFlashAttribute("flashError", "Create at least one Customer Journey in Step 3 before running a baseline assessment.");
            }
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", "Baseline assessment failed: " + ex.getResponseBodyAsString());
        }
        return "redirect:/setup";
    }

    @PostMapping("/settings/connections/create")
    public String createConnection(@ModelAttribute("tenantId") UUID tenantId,
                                   @ModelAttribute("environmentId") UUID envId,
                                   @ModelAttribute("actorId") UUID actorId,
                                   @RequestParam String connectionName,
                                   @RequestParam String provider,
                                   @RequestParam(defaultValue = "READ_ONLY") String accessLevel,
                                   @RequestParam(defaultValue = "") String externalAccountId,
                                   @RequestParam(defaultValue = "") String compartmentOrScope,
                                   @RequestParam(defaultValue = "") String roleArnOrProfile,
                                   @RequestParam(defaultValue = "") String externalId,
                                   @RequestParam(defaultValue = "") String regions,
                                   @RequestParam(defaultValue = "true") boolean continuousEnabled,
                                   @RequestHeader(value = "Referer", required = false) String referer,
                                   RedirectAttributes ra) {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", envId);
            body.put("connectionName", connectionName);
            body.put("provider", provider);
            body.put("accessLevel", accessLevel);
            body.put("telemetrySource", "LIVE_ADAPTER");
            if (!externalAccountId.isBlank()) {
                body.put("externalAccountId", externalAccountId.trim());
            }
            if (!compartmentOrScope.isBlank()) {
                body.put("compartmentOrScope", compartmentOrScope.trim());
            }
            if (!roleArnOrProfile.isBlank()) {
                body.put("roleArnOrProfile", roleArnOrProfile.trim());
            }
            if (!externalId.isBlank()) {
                body.put("externalId", externalId.trim());
            }
            body.put("regions", regions != null ? regions.trim() : "");
            body.put("continuousEnabled", continuousEnabled);
            edge.postJson("/v1/connections", actorId, null, body);
            ra.addFlashAttribute("flashSuccess",
                    "Registered multi-account/region connector [" + connectionName + "] (" + provider + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:" + safeRedirectTarget(referer, "/settings/connections");
    }

    @PostMapping("/settings/connections/poll-cloud")
    public String pollLiveCloud(@ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                @RequestParam(defaultValue = "GCP") String provider,
                                @RequestParam(defaultValue = "*") String scopeFilter,
                                @RequestParam(defaultValue = "") String region,
                                @RequestParam(defaultValue = "") String externalAccountId,
                                @RequestParam(defaultValue = "true") boolean includeRuntimeTelemetry,
                                @RequestHeader(value = "Referer", required = false) String referer,
                                RedirectAttributes ra) {
        try {
            Map<String, Object> invBody = new LinkedHashMap<>();
            invBody.put("tenantId", tenantId);
            invBody.put("environmentId", envId);
            invBody.put("provider", provider);
            invBody.put("scopeFilter", scopeFilter);
            if (!region.isBlank()) {
                invBody.put("region", region.trim());
            }
            if (!externalAccountId.isBlank()) {
                invBody.put("externalAccountId", externalAccountId.trim());
            }
            var invRes = edge.postJson("/v1/inventory/poll", actorId, null, invBody);
            StringBuilder msg = new StringBuilder("Polled " + provider + " live inventory ("
                    + invRes.getOrDefault("assetsNormalized", 0) + " assets, "
                    + (invRes.get("edges") instanceof List<?> l ? l.size() : 0) + " graph edges)");
            if ("GCP".equalsIgnoreCase(provider) && includeRuntimeTelemetry) {
                Map<String, Object> rtBody = new LinkedHashMap<>();
                rtBody.put("tenantId", tenantId);
                rtBody.put("environmentId", envId);
                if (!externalAccountId.isBlank()) {
                    rtBody.put("projectId", externalAccountId.trim());
                }
                rtBody.put("includeMetrics", true);
                rtBody.put("includeLogs", true);
                rtBody.put("windowMinutes", 60);
                rtBody.put("persist", true);
                var rtRes = edge.postJson("/v1/telemetry/poll/gcp", actorId, null, rtBody);
                msg.append("; GCP Runtime Telemetry: ")
                        .append(rtRes.getOrDefault("metricsCount", 0)).append(" metrics, ")
                        .append(rtRes.getOrDefault("logsCount", 0)).append(" audit/log events.");
            } else if ("AWS".equalsIgnoreCase(provider) && includeRuntimeTelemetry) {
                Map<String, Object> rtBody = new LinkedHashMap<>();
                rtBody.put("tenantId", tenantId);
                rtBody.put("environmentId", envId);
                if (!region.isBlank()) {
                    rtBody.put("region", region.trim());
                }
                rtBody.put("includeMetrics", true);
                rtBody.put("includeLogs", true);
                rtBody.put("windowMinutes", 60);
                rtBody.put("persist", true);
                var rtRes = edge.postJson("/v1/telemetry/poll/aws", actorId, null, rtBody);
                msg.append("; AWS CloudWatch Telemetry: ")
                        .append(rtRes.getOrDefault("metricsCount", 0)).append(" metrics, ")
                        .append(rtRes.getOrDefault("logsCount", 0)).append(" log signals.");
            } else if ("AZURE".equalsIgnoreCase(provider) && includeRuntimeTelemetry) {
                Map<String, Object> rtBody = new LinkedHashMap<>();
                rtBody.put("tenantId", tenantId);
                rtBody.put("environmentId", envId);
                if (!externalAccountId.isBlank()) {
                    rtBody.put("subscriptionId", externalAccountId.trim());
                }
                rtBody.put("includeMetrics", true);
                rtBody.put("includeLogs", true);
                rtBody.put("windowMinutes", 60);
                rtBody.put("persist", true);
                var rtRes = edge.postJson("/v1/telemetry/poll/azure", actorId, null, rtBody);
                msg.append("; Azure Monitor Telemetry: ")
                        .append(rtRes.getOrDefault("metricsCount", 0)).append(" metrics, ")
                        .append(rtRes.getOrDefault("logsCount", 0)).append(" activity log signals.");
            } else if ("OCI".equalsIgnoreCase(provider) && includeRuntimeTelemetry) {
                Map<String, Object> rtBody = new LinkedHashMap<>();
                rtBody.put("tenantId", tenantId);
                rtBody.put("environmentId", envId);
                if (!region.isBlank()) {
                    rtBody.put("region", region.trim());
                }
                if (!externalAccountId.isBlank()) {
                    rtBody.put("tenancyOcid", externalAccountId.trim());
                }
                rtBody.put("includeMetrics", true);
                rtBody.put("includeLogs", true);
                rtBody.put("windowMinutes", 60);
                rtBody.put("persist", true);
                var rtRes = edge.postJson("/v1/telemetry/poll/oci", actorId, null, rtBody);
                msg.append("; OCI Monitoring/Audit Telemetry: ")
                        .append(rtRes.getOrDefault("metricsCount", 0)).append(" metrics, ")
                        .append(rtRes.getOrDefault("logsCount", 0)).append(" audit events.");
            }
            ra.addFlashAttribute("flashSuccess", msg.toString());
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:" + safeRedirectTarget(referer, "/settings/connections");
    }

    @GetMapping("/assess")
    public String assess(Model model,
                         @ModelAttribute("tenantId") UUID tenantId,
                         @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "assess");
        var list = edge.getList("/v1/assessments?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        model.addAttribute("assessment", list.isEmpty() ? Map.of() : list.getFirst());
        return "assess";
    }

    @GetMapping("/assess/{assessmentId}/report")
    public String assessReport(@PathVariable UUID assessmentId,
                               Model model,
                               @ModelAttribute("tenantId") UUID tenantId,
                               @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "assess");
        model.addAttribute("assessment", edge.getObjectOrEmpty(
                "/v1/assessments/" + assessmentId + "?tenantId=" + tenantId + "&environmentId=" + envId));
        return "assess-report";
    }

    @PostMapping("/assess/{assessmentId}/reviews")
    public String submitAssessmentReview(@PathVariable UUID assessmentId,
                                         @ModelAttribute("tenantId") UUID tenantId,
                                         @ModelAttribute("environmentId") UUID envId,
                                         @ModelAttribute("actorId") UUID actorId,
                                         @ModelAttribute("actorName") String actorName,
                                         @RequestParam String reviewType,
                                         @RequestParam String outcome,
                                         RedirectAttributes ra) {
        try {
            edge.postJson("/v1/assessments/" + assessmentId + "/reviews", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "reviewType", reviewType, "reviewerName", actorName, "outcome", outcome
            ));
            ra.addFlashAttribute("flashSuccess", reviewType + " review recorded as " + outcome + ".");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/assess/" + assessmentId + "/report";
    }

    @PostMapping("/assess/{assessmentId}/envelopes")
    public String sealAssessmentEnvelope(@PathVariable UUID assessmentId,
                                         @ModelAttribute("tenantId") UUID tenantId,
                                         @ModelAttribute("environmentId") UUID envId,
                                         @ModelAttribute("actorId") UUID actorId,
                                         RedirectAttributes ra) {
        try {
            var res = edge.postJson(
                    "/v1/assessments/" + assessmentId + "/envelopes?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "RS256 DecisionEnvelope sealed: " + res.get("envelopeId"));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/assess/" + assessmentId + "/report";
    }

    @PostMapping("/assess/verify-replay")
    public String verifyAssessmentEnvelope(@RequestParam UUID assessmentId,
                                           @RequestParam UUID envelopeId,
                                           @ModelAttribute("tenantId") UUID tenantId,
                                           @ModelAttribute("environmentId") UUID envId,
                                           @ModelAttribute("actorId") UUID actorId,
                                           RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/decision-replays", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId, "envelopeId", envelopeId
            ));
            ra.addFlashAttribute("flashSuccess",
                    "Replay verification: " + res.get("status") + " — " + res.get("message"));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/assess/" + assessmentId + "/report";
    }

    @GetMapping("/control")
    public String control(Model model,
                          @ModelAttribute("tenantId") UUID tenantId,
                          @ModelAttribute("environmentId") UUID envId,
                          @RequestParam(required = false) String service) {
        return renderControlView("overview", service, model, tenantId, envId);
    }

    @GetMapping("/control/approvals")
    public String controlApprovals(Model model,
                                   @ModelAttribute("tenantId") UUID tenantId,
                                   @ModelAttribute("environmentId") UUID envId,
                                   @RequestParam(required = false) String service) {
        return renderControlView("approvals", service, model, tenantId, envId);
    }

    private String renderControlView(String controlMode, String selectedServiceCanonicalId,
                                     Model model, UUID tenantId, UUID envId) {
        model.addAttribute("activeNav", "control");
        model.addAttribute("controlMode", controlMode);
        var evals = edge.getList("/v1/control/evaluations?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        var services = edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        var journeys = edge.getList("/v1/customer-journeys?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);

        Map<String, Map<?, ?>> evalByService = new java.util.LinkedHashMap<>();
        Map<String, Map<?, ?>> evalBySlug = new java.util.LinkedHashMap<>();
        for (Map<?, ?> ev : evals) {
            String cid = String.valueOf(ev.get("serviceCanonicalId"));
            evalByService.putIfAbsent(cid, ev);
            evalBySlug.putIfAbsent(serviceSlugKey(cid), ev);
        }
        Map<String, List<String>> journeyNamesByServiceId = loadJourneyNamesByServiceId(tenantId, envId, journeys);

        List<Map<String, Object>> fleetRows = new java.util.ArrayList<>();
        int normalCount = 0;
        int degradedCount = 0;
        int unknownCount = 0;
        for (Map<?, ?> svc : services) {
            String cid = String.valueOf(svc.get("canonicalId"));
            String svcId = String.valueOf(svc.get("serviceId"));
            Map<?, ?> ev = resolveEvaluation(cid, evalByService, evalBySlug);
            String state = ev != null && ev.get("riskState") != null ? String.valueOf(ev.get("riskState")) : "UNKNOWN";
            if ("NORMAL".equals(state)) normalCount++;
            else if ("UNKNOWN".equals(state)) unknownCount++;
            else degradedCount++;

            List<String> linkedJourneys = journeyNamesByServiceId.get(svcId);
            String resolvedJourney = (linkedJourneys != null && !linkedJourneys.isEmpty())
                    ? String.join(", ", linkedJourneys)
                    : (ev != null && ev.get("journeyName") != null && !String.valueOf(ev.get("journeyName")).isBlank()
                            ? String.valueOf(ev.get("journeyName"))
                            : "Unmapped");

            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("canonicalId", cid);
            row.put("name", String.valueOf(svc.get("name")));
            row.put("domain", svc.get("domain") != null ? String.valueOf(svc.get("domain")) : "Core");
            row.put("criticality", svc.get("criticality") != null ? String.valueOf(svc.get("criticality")) : "P1");
            row.put("riskState", state);
            row.put("observedSliValue", ev != null && ev.get("observedSliValue") != null ? ev.get("observedSliValue") : "--");
            row.put("journeyName", resolvedJourney);
            row.put("ownerName", ev != null && ev.get("ownerName") != null ? String.valueOf(ev.get("ownerName")) : "Unassigned");
            fleetRows.add(row);
        }

        Map<?, ?> activeEval = Map.of();
        if (selectedServiceCanonicalId != null && !selectedServiceCanonicalId.isBlank()) {
            Map<?, ?> matched = resolveEvaluation(selectedServiceCanonicalId, evalByService, evalBySlug);
            if (matched != null) {
                activeEval = matched;
            }
        } else if (!evals.isEmpty()) {
            activeEval = evals.getFirst();
        }

        model.addAttribute("evaluation", activeEval);
        model.addAttribute("evaluations", evals);
        model.addAttribute("services", services);
        model.addAttribute("journeys", journeys);
        model.addAttribute("fleetRows", fleetRows);
        model.addAttribute("fleetSummary", Map.of(
                "total", fleetRows.size(),
                "normal", normalCount,
                "degraded", degradedCount,
                "unknown", unknownCount,
                "journeys", journeys.size()
        ));
        model.addAttribute("selectedServiceCanonicalId", selectedServiceCanonicalId);
        model.addAttribute("proposals", edge.getList("/v1/policy/proposals?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("authorizations", edge.getList("/v1/policy/authorizations?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "control";
    }

    @GetMapping(value = "/control/export", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> exportControlSnapshot(
            @ModelAttribute("tenantId") UUID tenantId,
            @ModelAttribute("environmentId") UUID envId) {
        var evals = edge.getList("/v1/control/evaluations?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        var proposals = edge.getList("/v1/policy/proposals?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        var auths = edge.getList("/v1/policy/authorizations?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("exportedAt", Instant.now().toString());
        snapshot.put("tenantId", tenantId);
        snapshot.put("environmentId", envId);
        snapshot.put("evaluation", evals.isEmpty() ? Map.of() : evals.getFirst());
        snapshot.put("proposals", proposals);
        snapshot.put("authorizations", auths);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"uacrf-control-timeline-snapshot.json\"")
                .body(snapshot);
    }

    @GetMapping(value = "/events/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamDashboardEvents(@ModelAttribute("tenantId") UUID tenantId,
                                            @ModelAttribute("environmentId") UUID envId) {
        SseEmitter emitter = new SseEmitter(60_000L);
        Runnable pushSnapshot = () -> {
            try {
                var evals = edge.getList("/v1/control/evaluations?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
                var conns = edge.getList("/v1/connections?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
                var proposals = edge.getList("/v1/policy/proposals?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
                Map<String, Object> firstEval = evals.isEmpty() ? Map.of() : evals.getFirst();
                Map<String, Object> payload = Map.of(
                        "timestamp", Instant.now().toString(),
                        "riskState", String.valueOf(firstEval.getOrDefault("riskState", "UNKNOWN")),
                        "observedSliValue", String.valueOf(firstEval.getOrDefault("observedSliValue", "--")),
                        "connectionsCount", conns.size(),
                        "proposalsCount", proposals.size()
                );
                emitter.send(SseEmitter.event().name("snapshot").data(payload));
            } catch (Exception ex) {
                emitter.complete();
            }
        };
        pushSnapshot.run();
        ScheduledFuture<?> future = sseScheduler.scheduleAtFixedRate(pushSnapshot, 4, 4, TimeUnit.SECONDS);
        emitter.onCompletion(() -> future.cancel(true));
        emitter.onTimeout(() -> {
            future.cancel(true);
            emitter.complete();
        });
        emitter.onError(ex -> future.cancel(true));
        return emitter;
    }

    @PostMapping("/control/evaluate")
    public String evaluateControl(@ModelAttribute("tenantId") UUID tenantId,
                                  @ModelAttribute("environmentId") UUID envId,
                                  @ModelAttribute("actorId") UUID actorId,
                                  @RequestParam(required = false) String serviceCanonicalId,
                                  @RequestParam Double orderSuccessRatePct,
                                  RedirectAttributes ra) {
        try {
            var svcs = edge.getList("/v1/services?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
            if (svcs.isEmpty()) {
                ra.addFlashAttribute("flashError",
                        "No services registered in this environment yet. Onboard a service in /setup or connect telemetry first.");
                return "redirect:/control";
            }
            Map<?, ?> selected = svcs.getFirst();
            if (serviceCanonicalId != null && !serviceCanonicalId.isBlank()) {
                String targetSlug = serviceSlugKey(serviceCanonicalId);
                for (Map<?, ?> candidate : svcs) {
                    String candCid = String.valueOf(candidate.get("canonicalId"));
                    if (serviceCanonicalId.equals(candCid) || targetSlug.equals(serviceSlugKey(candCid))) {
                        selected = candidate;
                        break;
                    }
                }
            }
            String canonical = String.valueOf(selected.get("canonicalId"));
            String svcName = String.valueOf(selected.get("name"));
            String svcId = String.valueOf(selected.get("serviceId"));
            var journeys = edge.getList("/v1/customer-journeys?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
            Map<String, List<String>> journeyNamesByServiceId = loadJourneyNamesByServiceId(tenantId, envId, journeys);
            List<String> linkedJourneys = journeyNamesByServiceId.get(svcId);
            String journeyLabel = (linkedJourneys != null && !linkedJourneys.isEmpty())
                    ? String.join(", ", linkedJourneys)
                    : (selected.get("domain") != null ? String.valueOf(selected.get("domain")) : "Unmapped");
            String owner = selected.get("ownerName") != null ? String.valueOf(selected.get("ownerName")) : "Platform Owner";
            var res = edge.postJson("/v1/control/evaluate", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "serviceCanonicalId", canonical,
                    "serviceName", svcName, "journeyName", journeyLabel,
                    "ownerName", owner,
                    "orderSuccessRatePct", orderSuccessRatePct
            ));
            ra.addFlashAttribute("flashSuccess", "Rule evaluation completed -> RiskState: " + res.get("riskState"));
            return "redirect:/control?service=" + org.springframework.web.util.UriUtils.encodeQueryParam(canonical, java.nio.charset.StandardCharsets.UTF_8);
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/control";
    }

    private static String serviceSlugKey(String canonicalId) {
        if (canonicalId == null) {
            return "";
        }
        String norm = canonicalId.trim().toLowerCase(java.util.Locale.ROOT);
        if (norm.startsWith("urn:uacrf:service:")) {
            return norm.substring("urn:uacrf:service:".length());
        }
        if (norm.startsWith("urn:uacrf:svc:")) {
            return norm.substring("urn:uacrf:svc:".length());
        }
        if (norm.startsWith("service:")) {
            return norm.substring("service:".length());
        }
        return norm;
    }

    private static Map<?, ?> resolveEvaluation(
            String canonicalId,
            Map<String, Map<?, ?>> evalByService,
            Map<String, Map<?, ?>> evalBySlug) {
        if (canonicalId == null) {
            return null;
        }
        Map<?, ?> exact = evalByService.get(canonicalId);
        if (exact != null) {
            return exact;
        }
        return evalBySlug.get(serviceSlugKey(canonicalId));
    }

    private Map<String, List<String>> loadJourneyNamesByServiceId(UUID tenantId, UUID envId, List<?> journeys) {
        Map<String, List<String>> byService = new java.util.LinkedHashMap<>();
        if (journeys == null || journeys.isEmpty()) {
            return byService;
        }
        for (Object jObj : journeys) {
            if (!(jObj instanceof Map<?, ?> jMap) || jMap.get("journeyId") == null) {
                continue;
            }
            String journeyId = String.valueOf(jMap.get("journeyId"));
            String fallbackName = jMap.get("name") != null ? String.valueOf(jMap.get("name")) : journeyId;
            var detail = edge.getObjectOrEmpty(
                    "/v1/customer-journeys/" + journeyId + "?tenantId=" + tenantId + "&environmentId=" + envId);
            String journeyName = detail.get("journey") instanceof Map<?, ?> jm && jm.get("name") != null
                    ? String.valueOf(jm.get("name"))
                    : fallbackName;
            if (detail.get("capabilities") instanceof List<?> caps) {
                for (Object capObj : caps) {
                    if (capObj instanceof Map<?, ?> cap && cap.get("targetId") != null) {
                        String kind = cap.get("capabilityKind") != null ? String.valueOf(cap.get("capabilityKind")) : "SERVICE";
                        if ("SERVICE".equalsIgnoreCase(kind) || "AGENT_WORKLOAD".equalsIgnoreCase(kind)) {
                            String targetId = String.valueOf(cap.get("targetId"));
                            byService.computeIfAbsent(targetId, k -> new java.util.ArrayList<>());
                            if (!byService.get(targetId).contains(journeyName)) {
                                byService.get(targetId).add(journeyName);
                            }
                        }
                    }
                }
            }
        }
        return byService;
    }

    @PostMapping("/control/proposals/{proposalId}/approve")
    public String approveProposal(@PathVariable UUID proposalId,
                                  @ModelAttribute("tenantId") UUID tenantId,
                                  @ModelAttribute("environmentId") UUID envId,
                                  @ModelAttribute("actorId") UUID actorId,
                                  @ModelAttribute("actorName") String actorName,
                                  @RequestParam String decision,
                                  RedirectAttributes ra) {
        try {
            edge.postJson("/v1/policy/proposals/" + proposalId + "/approve", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "approverName", actorName, "decision", decision
            ));
            ra.addFlashAttribute("flashSuccess", "Proposal approval decision recorded.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/control";
    }

    @PostMapping("/control/proposals/{proposalId}/authorize")
    public String authorizeProposal(@PathVariable UUID proposalId,
                                    @ModelAttribute("tenantId") UUID tenantId,
                                    @ModelAttribute("environmentId") UUID envId,
                                    @ModelAttribute("actorId") UUID actorId,
                                    @RequestParam String graphRevision,
                                    @RequestParam String subgraphDigest,
                                    RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/policy/proposals/" + proposalId + "/authorizations", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "currentGraphRevision", graphRevision, "currentSubgraphDigest", subgraphDigest,
                    "currentBlastRadiusCount", 1, "fallbackChanged", false, "audience", "k8s-rollback-adapter"
            ));
            ra.addFlashAttribute("flashSuccess",
                    "Bounded RS256 Authorization issued (" + res.get("deltaClassification") + ", nonce=" + res.get("nonce") + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/control";
    }

    @GetMapping("/recover")
    public String recover(Model model,
                          @ModelAttribute("tenantId") UUID tenantId,
                          @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "recover");
        model.addAttribute("killSwitch", edge.getObjectOrEmpty("/v1/recovery/kill-switch?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("livePolicy", edge.getObjectOrEmpty("/v1/recovery/live-mode?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("executions", edge.getList("/v1/recovery/executions?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "recover";
    }

    @PostMapping("/recover/live-mode")
    public String toggleLiveExecutionMode(@ModelAttribute("tenantId") UUID tenantId,
                                          @ModelAttribute("environmentId") UUID envId,
                                          @ModelAttribute("actorId") UUID actorId,
                                          @ModelAttribute("actorName") String actorName,
                                          @RequestParam boolean enabled,
                                          RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/recovery/live-mode", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "enabled", enabled,
                    "reason", enabled ? "Operator toggled live execution ON via UX01" : "Operator switched recovery back to safe DRY-RUN",
                    "updatedBy", actorName
            ));
            String effectiveMode = String.valueOf(res.getOrDefault("effectiveMode", "DRY_RUN_SIMULATED"));
            if (enabled && "DRY_RUN_SIMULATED".equals(effectiveMode)) {
                ra.addFlashAttribute("flashSuccess",
                        "Tenant live-mode toggle set to ON, but server lock UACRF_RECOVERY_LIVE_ENABLED=false keeps effectiveMode=DRY_RUN_SIMULATED.");
            } else {
                ra.addFlashAttribute("flashSuccess", "Recovery execution mode updated: " + effectiveMode);
            }
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/recover";
    }

    @PostMapping("/recover/kill-switch")
    public String toggleKillSwitch(@ModelAttribute("tenantId") UUID tenantId,
                                   @ModelAttribute("environmentId") UUID envId,
                                   @ModelAttribute("actorId") UUID actorId,
                                   @ModelAttribute("actorName") String actorName,
                                   @RequestParam boolean active,
                                   RedirectAttributes ra) {
        try {
            edge.postJson("/v1/recovery/kill-switch", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "active", active,
                    "reason", active ? "Operator activated kill switch from UI" : "Operator resumed execution readiness",
                    "updatedBy", actorName
            ));
            ra.addFlashAttribute("flashSuccess", "Recovery kill switch state updated: active=" + active);
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/recover";
    }

    @PostMapping("/recover/executions/{executionId}/confirm")
    public String confirmManualExecution(@PathVariable UUID executionId,
                                         @ModelAttribute("tenantId") UUID tenantId,
                                         @ModelAttribute("environmentId") UUID envId,
                                         @ModelAttribute("actorId") UUID actorId,
                                         @ModelAttribute("actorName") String actorName,
                                         @RequestParam(required = false) String serviceCanonicalId,
                                         @RequestParam String outcome,
                                         @RequestParam(required = false) String verificationNotes,
                                         RedirectAttributes ra) {
        try {
            String observedHealthSummary = resolveReadOnlyHealthSummary(tenantId, envId, serviceCanonicalId);
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", envId);
            body.put("confirmedBy", actorName);
            body.put("outcome", outcome);
            body.put("observedHealthSummary", observedHealthSummary);
            body.put("verificationNotes", verificationNotes != null ? verificationNotes : "");
            var res = edge.postJson("/v1/recovery/executions/" + executionId + "/confirm-manual", actorId, null, body);
            ra.addFlashAttribute("flashSuccess",
                    "HITL status recorded: " + res.getOrDefault("hitlStatus", outcome)
                            + " (" + observedHealthSummary + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/recover";
    }

    private String resolveReadOnlyHealthSummary(UUID tenantId, UUID envId, String serviceCanonicalId) {
        var evals = edge.getList("/v1/control/evaluations?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        if (evals == null || evals.isEmpty()) {
            return "No S05 read-only evaluation recorded yet (RiskState=UNKNOWN)";
        }
        String targetSlug = serviceSlugKey(serviceCanonicalId);
        Map<?, ?> match = null;
        for (Object obj : evals) {
            if (obj instanceof Map<?, ?> m) {
                String cid = m.get("serviceCanonicalId") != null ? String.valueOf(m.get("serviceCanonicalId")) : "";
                if ((serviceCanonicalId != null && serviceCanonicalId.equals(cid))
                        || (!targetSlug.isEmpty() && targetSlug.equals(serviceSlugKey(cid)))) {
                    match = m;
                    break;
                }
            }
        }
        if (match == null) {
            return "Service un-evaluated in S05 (RiskState=UNKNOWN — poll read-only connections if needed)";
        }
        Object risk = match.get("riskState");
        Object sli = match.get("observedSliValue");
        return "S05 RiskState=" + (risk != null ? risk : "UNKNOWN")
                + (sli != null ? ", observedSli=" + sli : "");
    }

    @GetMapping("/knowledge")
    public String knowledge(Model model,
                            @ModelAttribute("tenantId") UUID tenantId,
                            @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "knowledge");
        model.addAttribute("articles", edge.getList("/v1/knowledge/articles?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("learningItems", edge.getList("/v1/learning/items?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("adaptations", edge.getList("/v1/adaptations?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("benchmarks", edge.getObjectOrEmpty("/v1/quantitative/benchmarks"));
        return "knowledge";
    }

    @PostMapping("/knowledge/adaptations")
    public String proposeAdaptation(@ModelAttribute("tenantId") UUID tenantId,
                                    @ModelAttribute("environmentId") UUID envId,
                                    @ModelAttribute("actorId") UUID actorId,
                                    @ModelAttribute("actorName") String actorName,
                                    @RequestParam(required = false) UUID learningId,
                                    @RequestParam String artifactType,
                                    @RequestParam String targetRef,
                                    @RequestParam String rationale,
                                    @RequestParam UUID accountableOwnerId,
                                    RedirectAttributes ra) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("tenantId", tenantId);
            payload.put("environmentId", envId);
            if (learningId != null) {
                payload.put("learningId", learningId);
            }
            payload.put("artifactType", artifactType);
            payload.put("targetRef", targetRef);
            payload.put("rationale", rationale);
            payload.put("proposerName", actorName);
            payload.put("accountableOwnerId", accountableOwnerId);
            edge.postJson("/v1/adaptations/propose", actorId, null, payload);
            ra.addFlashAttribute("flashSuccess", "Adaptation proposal submitted for independent review.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/knowledge";
    }

    @PostMapping("/knowledge/adaptations/{proposalId}/decision")
    public String decideAdaptation(@PathVariable UUID proposalId,
                                   @ModelAttribute("tenantId") UUID tenantId,
                                   @ModelAttribute("environmentId") UUID envId,
                                   @ModelAttribute("actorId") UUID actorId,
                                   @ModelAttribute("actorName") String actorName,
                                   @RequestParam String decision,
                                   @RequestParam(defaultValue = "Reviewed in UX01 Knowledge Desk") String decisionNotes,
                                   RedirectAttributes ra) {
        try {
            edge.postJson("/v1/adaptations/" + proposalId + "/decision", actorId, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "reviewerName", actorName,
                    "decision", decision,
                    "decisionNotes", decisionNotes
            ));
            ra.addFlashAttribute("flashSuccess", "Adaptation decision recorded (" + decision + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/knowledge";
    }

    @PostMapping("/knowledge/learning/{learningId}/close")
    public String closeLearning(@PathVariable UUID learningId,
                                @ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                @RequestParam(required = false) String verificationDigest,
                                RedirectAttributes ra) {
        try {
            edge.postJson("/v1/learning/items/" + learningId + "/close", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "verificationDigest", verificationDigest != null ? verificationDigest : ""
            ));
            ra.addFlashAttribute("flashSuccess", "Learning item verified and closed.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/knowledge";
    }

    @GetMapping("/advisory")
    public String advisory(Model model,
                           @ModelAttribute("tenantId") UUID tenantId,
                           @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "advisory");
        model.addAttribute("config", edge.getObjectOrEmpty("/v1/advisory/config?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("llmStatus", edge.getObjectOrEmpty("/v1/advisory/llm-status"));
        model.addAttribute("findings", edge.getList("/v1/advisory/findings?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "advisory";
    }

    @GetMapping("/advisory/setup")
    public String advisorySetup(Model model,
                                @ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "advisory");
        model.addAttribute("config", edge.getObjectOrEmpty("/v1/advisory/config?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("llmStatus", edge.getObjectOrEmpty("/v1/advisory/llm-status"));
        return "advisory-setup";
    }

    @PostMapping("/advisory/runs")
    public String runAdvisoryAnalysis(@ModelAttribute("tenantId") UUID tenantId,
                                      @ModelAttribute("environmentId") UUID envId,
                                      @ModelAttribute("actorId") UUID actorId,
                                      @ModelAttribute("actorName") String actorName,
                                      @RequestParam(defaultValue = "CASE-SANDBOX-01") String caseCode,
                                      @RequestParam(defaultValue = "GR-1044") String contextRef,
                                      @RequestParam String queryPrompt,
                                      @RequestParam(defaultValue = "single") String mode,
                                      RedirectAttributes ra) {
        try {
            String endpoint = "coordinated".equalsIgnoreCase(mode)
                    ? "/v1/advisory/runs/coordinated"
                    : "/v1/advisory/runs";
            var created = edge.postJson(endpoint, actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "caseCode", caseCode,
                    "contextRef", contextRef,
                    "queryPrompt", queryPrompt,
                    "humanReviewer", actorName
            ));
            ra.addFlashAttribute("flashSuccess", "Advisory draft synthesized via "
                    + created.getOrDefault("producerRole", "S09 Advisory") + ".");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/advisory";
    }

    @PostMapping("/advisory/toggle")
    public String toggleAdvisory(@ModelAttribute("tenantId") UUID tenantId,
                                 @ModelAttribute("environmentId") UUID envId,
                                 @ModelAttribute("actorId") UUID actorId,
                                 @RequestParam boolean enabled,
                                 RedirectAttributes ra) {
        try {
            edge.postJson("/v1/advisory/config/toggle?tenantId=" + tenantId + "&environmentId=" + envId + "&enabled=" + enabled,
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Solution-specific agent advisors enabled=" + enabled);
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/advisory";
    }

    @PostMapping("/advisory/findings/{findingId}/review")
    public String reviewAdvisoryFinding(@PathVariable UUID findingId,
                                        @ModelAttribute("tenantId") UUID tenantId,
                                        @ModelAttribute("environmentId") UUID envId,
                                        @ModelAttribute("actorId") UUID actorId,
                                        @RequestParam String decision,
                                        RedirectAttributes ra) {
        try {
            edge.postJson("/v1/advisory/findings/" + findingId + "/review", actorId, null, Map.of(
                    "tenantId", tenantId, "environmentId", envId, "decision", decision
            ));
            ra.addFlashAttribute("flashSuccess", "Advisory review decision recorded (" + decision + "); blocking dissent preserved.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/advisory";
    }

    @PostMapping("/advisory/findings/bulk-review")
    public String bulkReviewAdvisoryFindings(@RequestParam(required = false) List<UUID> findingIds,
                                             @ModelAttribute("tenantId") UUID tenantId,
                                             @ModelAttribute("environmentId") UUID envId,
                                             @ModelAttribute("actorId") UUID actorId,
                                             @RequestParam String decision,
                                             @RequestParam(required = false) String rationale,
                                             RedirectAttributes ra) {
        if (findingIds == null || findingIds.isEmpty()) {
            ra.addFlashAttribute("flashError", "Select at least one advisory finding for bulk disposition.");
            return "redirect:/advisory";
        }
        int processed = 0;
        for (UUID fid : findingIds) {
            try {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("tenantId", tenantId);
                body.put("environmentId", envId);
                body.put("decision", decision);
                if (rationale != null && !rationale.isBlank()) {
                    body.put("rationale", rationale);
                }
                edge.postJson("/v1/advisory/findings/" + fid + "/review", actorId, null, body);
                processed++;
            } catch (RestClientResponseException ex) {
                ra.addFlashAttribute("flashError", "Bulk review stopped at finding " + fid + ": " + ex.getResponseBodyAsString());
                return "redirect:/advisory";
            }
        }
        ra.addFlashAttribute("flashSuccess",
                "Bulk disposition (" + decision + ") recorded for " + processed + " finding(s); blocking dissent preserved.");
        return "redirect:/advisory";
    }

    @GetMapping("/assurance")
    public String assurance(Model model,
                            @ModelAttribute("tenantId") UUID tenantId,
                            @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "assurance");
        model.addAttribute("crosswalk", edge.getList("/v1/reporting/crosswalk", Map.class));
        model.addAttribute("rooms", edge.getList("/v1/assurance-rooms?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("metering", edge.getList("/v1/reporting/metering?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "assurance";
    }

    @PostMapping("/assurance/rooms")
    public String createAssuranceRoom(@ModelAttribute("tenantId") UUID tenantId,
                                      @ModelAttribute("environmentId") UUID envId,
                                      @ModelAttribute("actorId") UUID actorId,
                                      @ModelAttribute("actorName") String actorName,
                                      @RequestParam String auditorOrganization,
                                      @RequestParam String recipientEmail,
                                      @RequestParam String frameworks,
                                      @RequestParam int ttlHours,
                                      RedirectAttributes ra) {
        try {
            var fwList = java.util.Arrays.stream(frameworks.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
            var created = edge.postJson("/v1/assurance-rooms", actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId, "environmentId", envId,
                    "auditorOrganization", auditorOrganization, "recipientEmail", recipientEmail,
                    "frameworks", fwList, "ttlHours", ttlHours, "createdBy", actorName
            ));
            ra.addFlashAttribute("flashSuccess", "Watermarked Assurance Room issued. Bundle SHA-256: "
                    + created.getOrDefault("bundleSha256", "ok"));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/assurance";
    }

    @GetMapping("/compute")
    public String compute(Model model,
                          @ModelAttribute("tenantId") UUID tenantId,
                          @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "compute");
        model.addAttribute("placements", edge.getList("/v1/compute-placements?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("aliases", edge.getList("/v1/provider-aliases?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "compute";
    }

    @GetMapping("/models")
    public String models(Model model,
                         @ModelAttribute("tenantId") UUID tenantId,
                         @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "models");
        model.addAttribute("models", edge.getList("/v1/models?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("trainingPolicy", edge.getObjectOrEmpty("/v1/models/training-policy?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("trainingJobs", edge.getList("/v1/models/training-jobs?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "models";
    }

    @PostMapping("/models/training-policy")
    public String toggleMlTrainingPolicy(@ModelAttribute("tenantId") UUID tenantId,
                                         @ModelAttribute("environmentId") UUID envId,
                                         @ModelAttribute("actorId") UUID actorId,
                                         @RequestParam boolean enabled,
                                         @RequestParam(defaultValue = "torch") String kerasBackend,
                                         @RequestParam(defaultValue = "2") int rayWorkers,
                                         RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/models/training-policy", actorId, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "enabled", enabled,
                    "kerasBackend", kerasBackend,
                    "rayWorkers", rayWorkers,
                    "autoDemoteOnDrift", true
            ));
            String effectiveMode = String.valueOf(res.getOrDefault("effectiveMode", "DISABLED"));
            if (enabled && "DISABLED".equals(effectiveMode)) {
                ra.addFlashAttribute("flashSuccess",
                        "Tenant ML training toggle set to ON, while server lock UACRF_ML_TRAINING_ENABLED=false keeps effectiveMode=DISABLED.");
            } else {
                ra.addFlashAttribute("flashSuccess", "ML training toggle updated: " + effectiveMode);
            }
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/models";
    }

    @PostMapping("/models/training-jobs")
    public String triggerMlTrainingJob(@ModelAttribute("tenantId") UUID tenantId,
                                       @ModelAttribute("environmentId") UUID envId,
                                       @ModelAttribute("actorId") UUID actorId,
                                       @RequestParam String modelName,
                                       @RequestParam String modelVersion,
                                       @RequestParam String datasetRef,
                                       @RequestParam(defaultValue = "torch") String kerasBackend,
                                       @RequestParam(defaultValue = "2") int rayWorkers,
                                       @RequestParam(defaultValue = "12") int epochs,
                                       RedirectAttributes ra) {
        try {
            var job = edge.postJson("/v1/models/training-jobs", actorId, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "modelName", modelName,
                    "modelVersion", modelVersion,
                    "datasetRef", datasetRef,
                    "kerasBackend", kerasBackend,
                    "rayWorkers", rayWorkers,
                    "epochs", epochs
            ));
            ra.addFlashAttribute("flashSuccess",
                    "Keras + Ray training finished (" + job.getOrDefault("framework", kerasBackend)
                            + ") and registered Model Card in SHADOW stage.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/models";
    }

    @PostMapping("/models/shadow-predict")
    public String shadowPredict(@ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                @RequestParam String modelName,
                                @RequestParam(defaultValue = "0.85") double appErrorBurn,
                                @RequestParam(defaultValue = "0.75") double infraCpuSat,
                                RedirectAttributes ra) {
        try {
            var pred = edge.postJson("/v1/models/shadow-predict", actorId, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "modelName", modelName,
                    "features", Map.of(
                            "infra_cpu_sat", infraCpuSat,
                            "app_error_burn", appErrorBurn
                    )
            ));
            ra.addFlashAttribute("flashSuccess",
                    "Ray Serve SHADOW score for " + modelName + ": probability="
                            + pred.getOrDefault("incident_probability", "?")
                            + " (" + pred.getOrDefault("shadow_risk_hint", "UNKNOWN") + ")");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/models";
    }

    @GetMapping("/orchestration")
    public String orchestration(Model model,
                                @ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "orchestration");
        model.addAttribute("llmProviders", edge.getList("/v1/advisory/llm-providers", Map.class));
        model.addAttribute("runs", edge.getList("/v1/orchestration-runs?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("breakGlassGrants", edge.getList("/v1/policy/break-glass?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "orchestration";
    }

    @GetMapping("/experiments")
    public String experiments(Model model,
                              @ModelAttribute("tenantId") UUID tenantId,
                              @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "experiments");
        model.addAttribute("experiments", edge.getList("/v1/experiments?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        return "experiments";
    }

    @PostMapping("/experiments")
    public String planExperiment(@ModelAttribute("tenantId") UUID tenantId,
                                 @ModelAttribute("environmentId") UUID envId,
                                 @ModelAttribute("actorId") UUID actorId,
                                 @RequestParam String experimentName,
                                 @RequestParam String targetServiceCanonicalId,
                                 @RequestParam String faultType,
                                 @RequestParam int blastRadiusPct,
                                 @RequestParam(defaultValue = "Error rate > 5% or missing probe") String stopCondition,
                                 RedirectAttributes ra) {
        try {
            edge.postJson("/v1/experiments", actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "experimentName", experimentName,
                    "targetServiceCanonicalId", targetServiceCanonicalId,
                    "faultType", faultType,
                    "blastRadiusPct", blastRadiusPct,
                    "stopCondition", stopCondition
            ));
            ra.addFlashAttribute("flashSuccess", "Controlled resilience test planned inside blast-radius cap.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/experiments";
    }

    @GetMapping("/settings/webhooks")
    public String webhooks(Model model,
                           @ModelAttribute("tenantId") UUID tenantId,
                           @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "webhooks");
        model.addAttribute("webhooks", edge.getList("/v1/reporting/webhooks?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("deliveries", edge.getList("/v1/reporting/webhooks/deliveries?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("oncallFreeze", edge.getObjectOrEmpty("/v1/reporting/integrations/oncall-freeze?tenantId=" + tenantId + "&environmentId=" + envId));
        return "webhooks";
    }

    @PostMapping("/settings/webhooks")
    public String createWebhook(@ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                @ModelAttribute("actorName") String actorName,
                                @RequestParam String subscriptionName,
                                @RequestParam String targetUrl,
                                @RequestParam String eventTypes,
                                @RequestParam(defaultValue = "CLOUDEVENTS") String channelType,
                                @RequestParam(required = false) String signingSecretHint,
                                RedirectAttributes ra) {
        try {
            edge.postJson("/v1/reporting/webhooks", actorId, UUID.randomUUID().toString(), Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "subscriptionName", subscriptionName,
                    "targetUrl", targetUrl,
                    "eventTypes", eventTypes,
                    "channelType", channelType,
                    "signingSecretHint", signingSecretHint == null ? "" : signingSecretHint,
                    "createdBy", actorName
            ));
            ra.addFlashAttribute("flashSuccess", "Registered " + channelType + " webhook subscription.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/webhooks";
    }

    @PostMapping("/settings/webhooks/oncall-freeze")
    public String updateOncallFreezeState(@ModelAttribute("tenantId") UUID tenantId,
                                         @ModelAttribute("environmentId") UUID envId,
                                         @ModelAttribute("actorId") UUID actorId,
                                         @RequestParam String provider,
                                         @RequestParam(defaultValue = "false") boolean freezeActive,
                                         @RequestParam(required = false) String activeIncidentRef,
                                         @RequestParam String oncallPrimaryEmail,
                                         @RequestParam(required = false) String reason,
                                         RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/reporting/integrations/oncall-freeze", actorId, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "provider", provider,
                    "freezeActive", freezeActive,
                    "activeIncidentRef", activeIncidentRef != null ? activeIncidentRef : "",
                    "oncallPrimaryEmail", oncallPrimaryEmail,
                    "reason", reason != null ? reason : ""
            ));
            ra.addFlashAttribute("flashSuccess", "On-call & Change Freeze state updated (" + res.getOrDefault("provider", provider)
                    + ", freezeActive=" + res.getOrDefault("freezeActive", freezeActive) + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/webhooks";
    }

    @PostMapping("/settings/webhooks/chatops-test")
    public String sendChatOpsOrTicketPreview(@ModelAttribute("tenantId") UUID tenantId,
                                             @ModelAttribute("environmentId") UUID envId,
                                             @ModelAttribute("actorId") UUID actorId,
                                             @RequestParam(defaultValue = "SLACK_APPROVAL") String actionKind,
                                             @RequestParam(defaultValue = "P2/P3 Approval · Checkout Recovery") String summaryTitle,
                                             RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/reporting/integrations/chatops-dispatch?tenantId=" + tenantId
                    + "&environmentId=" + envId + "&actionKind=" + actionKind
                    + "&summaryTitle=" + java.net.URLEncoder.encode(summaryTitle, java.nio.charset.StandardCharsets.UTF_8),
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Dispatched " + actionKind + " (" + res.getOrDefault("eventType", "") + ") across "
                    + res.getOrDefault("deliveriesDispatched", 0) + " matching subscription(s).");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/webhooks";
    }

    @PostMapping("/settings/webhooks/ci-gate-test")
    public String testShiftLeftCiGate(@ModelAttribute("tenantId") UUID tenantId,
                                      @ModelAttribute("environmentId") UUID envId,
                                      @ModelAttribute("actorId") UUID actorId,
                                      @RequestParam String serviceCanonicalId,
                                      @RequestParam(required = false) String sharedResourceTag,
                                      RedirectAttributes ra) {
        try {
            List<String> shared = (sharedResourceTag != null && !sharedResourceTag.isBlank())
                    ? List.of(sharedResourceTag.trim()) : List.of();
            var res = edge.postJson("/v1/policy/ci-gate", actorId, null, Map.ofEntries(
                    Map.entry("tenantId", tenantId),
                    Map.entry("environmentId", envId),
                    Map.entry("serviceCanonicalId", serviceCanonicalId),
                    Map.entry("environmentKind", "PRODUCTION"),
                    Map.entry("declaredDependencies", List.of("postgres-orders")),
                    Map.entry("sharedResources", shared),
                    Map.entry("multiRegionRequired", true),
                    Map.entry("reversible", true),
                    Map.entry("blastRadiusCount", 1),
                    Map.entry("runbookCertified", true),
                    Map.entry("proposedSloTargetPct", 99.9)
            ));
            String decision = String.valueOf(res.getOrDefault("decision", "BLOCK"));
            if ("ALLOW".equals(decision)) {
                ra.addFlashAttribute("flashSuccess", "Shift-Left CI Gate PASSED (ALLOW · exit 0 · " + res.getOrDefault("evaluationEngine", "OPA") + ").");
            } else {
                ra.addFlashAttribute("flashError", "Shift-Left CI Gate " + decision + " (exit " + res.get("exitCode") + "): " + res.get("sharedFateFindings"));
            }
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/webhooks";
    }

    @PostMapping("/settings/webhooks/{webhookId}/toggle")
    public String toggleWebhook(@PathVariable UUID webhookId,
                                @ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                @RequestParam boolean enabled,
                                RedirectAttributes ra) {
        try {
            edge.postJson("/v1/reporting/webhooks/" + webhookId + "/toggle?tenantId=" + tenantId
                    + "&environmentId=" + envId + "&enabled=" + enabled, actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Webhook subscription " + (enabled ? "enabled." : "paused."));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/webhooks";
    }

    @PostMapping("/settings/webhooks/{webhookId}/test")
    public String testWebhook(@PathVariable UUID webhookId,
                              @ModelAttribute("tenantId") UUID tenantId,
                              @ModelAttribute("environmentId") UUID envId,
                              @ModelAttribute("actorId") UUID actorId,
                              RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/reporting/webhooks/" + webhookId + "/test?tenantId=" + tenantId
                    + "&environmentId=" + envId, actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Webhook delivery verification: " + res.getOrDefault("lastDeliveryStatus", "OK"));
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/webhooks";
    }

    @PostMapping("/settings/webhooks/dispatch")
    public String dispatchWebhookBroadcast(@ModelAttribute("tenantId") UUID tenantId,
                                           @ModelAttribute("environmentId") UUID envId,
                                           @ModelAttribute("actorId") UUID actorId,
                                           @RequestParam(defaultValue = "uacrf.risk.state_changed") String eventType,
                                           RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/reporting/webhooks/dispatch?tenantId=" + tenantId
                    + "&environmentId=" + envId + "&eventType=" + eventType, actorId, null,
                    Map.of("source", "experience-ui", "service", "Checkout service"));
            ra.addFlashAttribute("flashSuccess",
                    "Signed CloudEvents broadcast (" + eventType + ") dispatched to " + res.getOrDefault("dispatchedCount", 0) + " endpoint(s).");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/webhooks";
    }

    @GetMapping("/settings/admin-suite")
    public String adminSuite(Model model,
                             @ModelAttribute("tenantId") UUID tenantId,
                             @ModelAttribute("environmentId") UUID envId) {
        model.addAttribute("activeNav", "admin-suite");
        model.addAttribute("finops", edge.getList("/v1/reporting/finops?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("pilots", edge.getList("/v1/reporting/pilots?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("conflicts", edge.getList("/v1/objectives/import-conflicts?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("webhooks", edge.getList("/v1/reporting/webhooks?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("engagements", edge.getList("/v1/reporting/engagements?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("sectorTemplates", edge.getList("/v1/sectors/templates", Map.class));
        model.addAttribute("sectorProfile", edge.getObjectOrEmpty("/v1/sectors/profile?tenantId=" + tenantId + "&environmentId=" + envId));
        return "admin-suite";
    }

    @PostMapping("/settings/admin-suite/sector-profile")
    public String updateSectorProfile(@ModelAttribute("tenantId") UUID tenantId,
                                      @ModelAttribute("environmentId") UUID envId,
                                      @ModelAttribute("actorId") UUID actorId,
                                      @RequestParam String sectorCode,
                                      @RequestParam int maxAutonomyLevel,
                                      @RequestParam(defaultValue = "false") boolean requiresDualApproval,
                                      @RequestHeader(value = "Referer", required = false) String referer,
                                      RedirectAttributes ra) {
        try {
            edge.putJson("/v1/sectors/profile", actorId, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "sectorCode", sectorCode,
                    "maxAutonomyLevel", maxAutonomyLevel,
                    "requiresDualApproval", requiresDualApproval
            ));
            ra.addFlashAttribute("flashSuccess", "Tenant sector profile & governed-autonomy ceiling updated (" + sectorCode + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:" + safeRedirectTarget(referer, "/settings/admin-suite");
    }

    @PostMapping("/settings/admin-suite/engagements")
    public String createCommercialEngagement(@ModelAttribute("tenantId") UUID tenantId,
                                             @ModelAttribute("environmentId") UUID envId,
                                             @ModelAttribute("actorId") UUID actorId,
                                             @RequestParam String accountName,
                                             @RequestParam String targetSegment,
                                             @RequestParam String buyerName,
                                             @RequestParam String championName,
                                             @RequestParam String fundedProblem,
                                             @RequestParam String criticalJourneyName,
                                             @RequestParam String raciOwner,
                                             @RequestParam String raciDependency,
                                             @RequestParam String raciAccess,
                                             @RequestParam String raciEvidence,
                                             @RequestParam String raciValidation,
                                             @RequestParam String raciApproval,
                                             @RequestParam(defaultValue = "0") BigDecimal laborCostUsd,
                                             @RequestParam(defaultValue = "0") BigDecimal contractedRevenueUsd,
                                             RedirectAttributes ra) {
        try {
            edge.postJson("/v1/reporting/engagements", actorId, null, Map.ofEntries(
                    Map.entry("tenantId", tenantId),
                    Map.entry("environmentId", envId),
                    Map.entry("accountName", accountName),
                    Map.entry("targetSegment", targetSegment),
                    Map.entry("buyerName", buyerName),
                    Map.entry("championName", championName),
                    Map.entry("fundedProblem", fundedProblem),
                    Map.entry("criticalJourneyName", criticalJourneyName),
                    Map.entry("raciOwner", raciOwner),
                    Map.entry("raciDependency", raciDependency),
                    Map.entry("raciAccess", raciAccess),
                    Map.entry("raciEvidence", raciEvidence),
                    Map.entry("raciValidation", raciValidation),
                    Map.entry("raciApproval", raciApproval),
                    Map.entry("laborCostUsd", laborCostUsd),
                    Map.entry("contractedRevenueUsd", contractedRevenueUsd)
            ));
            ra.addFlashAttribute("flashSuccess", "Commercial qualification, RACI roster & ERP P&L entry saved.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/admin-suite";
    }

    @GetMapping(value = "/settings/admin-suite/erp-export", produces = "text/csv")
    public ResponseEntity<String> downloadErpCsv(@ModelAttribute("tenantId") UUID tenantId,
                                                 @ModelAttribute("environmentId") UUID envId) {
        var jsonMap = edge.getObjectOrEmpty("/v1/reporting/erp-export?tenantId=" + tenantId + "&environmentId=" + envId + "&format=json");
        var engagements = edge.getList("/v1/reporting/engagements?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        StringBuilder sb = new StringBuilder("account_name,onboarding_stage,labor_cost_usd,partner_cost_usd,contracted_revenue_usd,net_margin_usd\n");
        for (var e : engagements) {
            sb.append(e.getOrDefault("accountName", "")).append(',')
                    .append(e.getOrDefault("onboardingStage", "")).append(',')
                    .append(e.getOrDefault("laborCostUsd", "0")).append(',')
                    .append(e.getOrDefault("partnerCostUsd", "0")).append(',')
                    .append(e.getOrDefault("contractedRevenueUsd", "0")).append(',')
                    .append(e.getOrDefault("netMarginUsd", "0")).append('\n');
        }
        if (engagements.isEmpty() && !jsonMap.isEmpty()) {
            sb.append("SNAPSHOT,EXPORTED,0,0,0,0\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"uacrf-erp-pnl.csv\"")
                .body(sb.toString());
    }

    @GetMapping(value = "/settings/admin-suite/oscal-ssp", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> downloadOscalSsp(@ModelAttribute("tenantId") UUID tenantId,
                                                                @ModelAttribute("environmentId") UUID envId) {
        var ssp = edge.getObjectOrEmpty("/v1/reporting/oscal-ssp?tenantId=" + tenantId + "&environmentId=" + envId);
        if (ssp.isEmpty()) {
            ssp = Map.of(
                    "oscal-version", "1.1.2",
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "note", "Start S14 Reporting Service to populate live control crosswalk bindings."
            );
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"uacrf-oscal-1.1.2-ssp.json\"")
                .body(ssp);
    }

    @GetMapping("/settings/billing")
    public String billing(Model model,
                          @ModelAttribute("tenantId") UUID tenantId,
                          @ModelAttribute("environmentId") UUID envId,
                          @RequestParam(required = false) String checkoutSession,
                          @RequestParam(required = false) String invoiceId) {
        model.addAttribute("activeNav", "billing");
        model.addAttribute("billingPlans", edge.getList("/v1/reporting/billing/plans", Map.class));
        model.addAttribute("billingStatus", edge.getObjectOrEmpty("/v1/reporting/billing/status?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("gatewayConfig", edge.getObjectOrEmpty("/v1/reporting/billing/gateway-config?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("subscription", edge.getObjectOrEmpty("/v1/reporting/billing/subscription?tenantId=" + tenantId + "&environmentId=" + envId));
        model.addAttribute("invoices", edge.getList("/v1/reporting/billing/invoices?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("metering", edge.getList("/v1/reporting/metering?tenantId=" + tenantId + "&environmentId=" + envId, Map.class));
        model.addAttribute("checkoutSession", checkoutSession);
        model.addAttribute("checkoutInvoiceId", invoiceId);
        return "billing";
    }

    @PostMapping("/settings/billing/gateway-config")
    public String saveBillingGatewayConfig(@ModelAttribute("tenantId") UUID tenantId,
                                           @ModelAttribute("environmentId") UUID envId,
                                           @ModelAttribute("actorId") UUID actorId,
                                           @RequestParam String stripeMode,
                                           @RequestParam(required = false) String testApiKey,
                                           @RequestParam(required = false) String testWebhookSecret,
                                           @RequestParam(required = false) String liveApiKey,
                                           @RequestParam(required = false) String liveWebhookSecret,
                                           @RequestParam(required = false) String publicBaseUrl,
                                           @RequestParam(defaultValue = "false") boolean clearTestSecrets,
                                           @RequestParam(defaultValue = "false") boolean clearLiveSecrets,
                                           RedirectAttributes ra) {
        try {
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", envId);
            body.put("stripeMode", stripeMode);
            body.put("testApiKey", testApiKey != null ? testApiKey : "");
            body.put("testWebhookSecret", testWebhookSecret != null ? testWebhookSecret : "");
            body.put("liveApiKey", liveApiKey != null ? liveApiKey : "");
            body.put("liveWebhookSecret", liveWebhookSecret != null ? liveWebhookSecret : "");
            body.put("publicBaseUrl", publicBaseUrl != null ? publicBaseUrl : "");
            body.put("clearTestSecrets", clearTestSecrets);
            body.put("clearLiveSecrets", clearLiveSecrets);
            var saved = edge.postJson("/v1/reporting/billing/gateway-config", actorId, null, body);
            ra.addFlashAttribute("flashSuccess", "Stripe gateway configuration saved (active mode: "
                    + saved.getOrDefault("stripeMode", stripeMode) + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/billing";
    }

    @PostMapping("/settings/billing/subscription")
    public String saveBillingSubscription(@ModelAttribute("tenantId") UUID tenantId,
                                          @ModelAttribute("environmentId") UUID envId,
                                          @ModelAttribute("actorId") UUID actorId,
                                          @RequestParam String skuCode,
                                          @RequestParam String editionCode,
                                          @RequestParam String billingCycle,
                                          @RequestParam String billingEmail,
                                          @RequestParam(defaultValue = "false") boolean autoErpSync,
                                          RedirectAttributes ra) {
        try {
            edge.postJson("/v1/reporting/billing/subscription", actorId, null, Map.of(
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "skuCode", skuCode,
                    "editionCode", editionCode,
                    "billingCycle", billingCycle,
                    "billingEmail", billingEmail,
                    "autoErpSync", autoErpSync
            ));
            ra.addFlashAttribute("flashSuccess", "Subscription plan saved (" + skuCode + " · " + editionCode + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/billing";
    }

    @PostMapping("/settings/billing/invoices/generate")
    public String generateBillingInvoice(@ModelAttribute("tenantId") UUID tenantId,
                                         @ModelAttribute("environmentId") UUID envId,
                                         @ModelAttribute("actorId") UUID actorId,
                                         RedirectAttributes ra) {
        try {
            var inv = edge.postJson("/v1/reporting/billing/invoices/generate?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Generated invoice " + inv.getOrDefault("invoiceNumber", "")
                    + " ($" + inv.getOrDefault("totalUsd", "0.00") + " USD).");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/billing";
    }

    @PostMapping("/settings/billing/invoices/{invoiceId}/checkout")
    public String startInvoiceCheckout(@PathVariable UUID invoiceId,
                                       @ModelAttribute("tenantId") UUID tenantId,
                                       @ModelAttribute("environmentId") UUID envId,
                                       @ModelAttribute("actorId") UUID actorId,
                                       RedirectAttributes ra) {
        try {
            var inv = edge.postJson("/v1/reporting/billing/invoices/" + invoiceId + "/checkout?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            String checkoutUrl = String.valueOf(inv.getOrDefault("checkoutUrl", "/settings/billing"));
            if (checkoutUrl.startsWith("https://")) {
                return "redirect:" + checkoutUrl;
            }
            return "redirect:" + safeRedirectTarget(checkoutUrl, "/settings/billing");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
            return "redirect:/settings/billing";
        }
    }

    @PostMapping("/settings/billing/invoices/{invoiceId}/mark-paid")
    public String settleInvoice(@PathVariable UUID invoiceId,
                                @ModelAttribute("tenantId") UUID tenantId,
                                @ModelAttribute("environmentId") UUID envId,
                                @ModelAttribute("actorId") UUID actorId,
                                RedirectAttributes ra) {
        try {
            var inv = edge.postJson("/v1/reporting/billing/invoices/" + invoiceId + "/mark-paid?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "Invoice " + inv.getOrDefault("invoiceNumber", "") + " marked PAID.");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/billing";
    }

    @PostMapping("/settings/billing/erp-push")
    public String pushInvoicesToErp(@ModelAttribute("tenantId") UUID tenantId,
                                    @ModelAttribute("environmentId") UUID envId,
                                    @ModelAttribute("actorId") UUID actorId,
                                    RedirectAttributes ra) {
        try {
            var res = edge.postJson("/v1/reporting/billing/erp-push?tenantId=" + tenantId + "&environmentId=" + envId,
                    actorId, null, Map.of());
            ra.addFlashAttribute("flashSuccess", "ERP sync processed (" + res.getOrDefault("syncedCount", 0)
                    + " invoice(s), status: " + res.getOrDefault("erpSyncStatus", "DRY_RUN_LOGGED") + ").");
        } catch (RestClientResponseException ex) {
            ra.addFlashAttribute("flashError", ex.getResponseBodyAsString());
        }
        return "redirect:/settings/billing";
    }
}
