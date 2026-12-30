package io.uacrf.edge.portal;

import jakarta.servlet.http.HttpSession;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

@Controller
public class PortalController {

    private final UacrfEdgeClient edge;
    private final PortalContextService contextService;
    private final ScheduledExecutorService sseScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "ux01-sse-heartbeat");
        t.setDaemon(true);
        return t;
    });

    public PortalController(UacrfEdgeClient edge, PortalContextService contextService) {
        this.edge = edge;
        this.contextService = contextService;
    }

    @GetMapping(value = {
            "/", "/setup", "/journeys", "/journeys/{journeyId}", "/services", "/agents", "/resources",
            "/settings/access", "/settings/roles", "/settings/audit", "/dependencies", "/ai-dependencies",
            "/evidence", "/evidence/quality", "/settings/connections", "/assess", "/assess/{assessmentId}/report",
            "/control", "/control/approvals", "/recover", "/knowledge", "/advisory", "/advisory/setup",
            "/assurance", "/compute", "/models", "/orchestration", "/experiments",
            "/settings/webhooks", "/settings/admin-suite", "/settings/billing", "/help"
    }, produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<byte[]> spaEntrypoint() throws IOException {
        var resource = new ClassPathResource("static/index.html");
        byte[] html;
        if (resource.exists()) {
            html = resource.getContentAsByteArray();
        } else {
            html = ("<!doctype html><html lang='en'><head><meta charset='UTF-8'><title>UACRF Control Plane</title></head>"
                    + "<body><a class='uacrf-skip-link' href='#main-content'>Skip to main content</a>"
                    + "<aside aria-label='Portal Navigation'><nav></nav></aside>"
                    + "<main id='main-content'><h1>UACRF Portal Bundle Pending Build</h1></main></body></html>")
                    .getBytes(StandardCharsets.UTF_8);
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noCache())
                .contentType(MediaType.TEXT_HTML)
                .body(html);
    }

    @PostMapping("/context/actor")
    public String switchActorLegacy(@RequestParam UUID actorId, @RequestParam String actorName,
                                    @RequestHeader(value = "Referer", required = false) String referer,
                                    HttpSession session) {
        if (contextService.isOidcEnabled()
                || SecurityContextHolder.getContext().getAuthentication() instanceof OAuth2AuthenticationToken) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "OIDC_MANAGED_IDENTITY: Dev actor switcher is disabled when Keycloak/OIDC authentication is active."
            );
        }
        session.setAttribute("actorId", actorId);
        session.setAttribute("actorName", actorName);
        return "redirect:" + (referer != null && !referer.isBlank() ? referer : "/");
    }

    @PostMapping("/context/environment")
    public String switchEnvironmentLegacy(@RequestParam UUID environmentId,
                                          @RequestHeader(value = "Referer", required = false) String referer,
                                          HttpSession session) {
        session.setAttribute("environmentId", environmentId);
        session.removeAttribute("actorId");
        session.removeAttribute("actorName");
        return "redirect:" + (referer != null && !referer.isBlank() ? referer : "/");
    }

    @GetMapping(value = "/control/export", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> exportControlSnapshot(HttpSession session) {
        var ctx = contextService.resolve(session);
        UUID tenantId = ctx.tenantId();
        UUID envId = ctx.environmentId();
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
    public SseEmitter streamDashboardEvents(HttpSession session) {
        var ctx = contextService.resolve(session);
        UUID tenantId = ctx.tenantId();
        UUID envId = ctx.environmentId();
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
        return emitter;
    }

    @GetMapping(value = "/settings/admin-suite/erp-export", produces = "text/csv")
    public ResponseEntity<String> downloadErpCsv(HttpSession session) {
        var ctx = contextService.resolve(session);
        UUID tenantId = ctx.tenantId();
        UUID envId = ctx.environmentId();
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
    public ResponseEntity<Map<String, Object>> downloadOscalSsp(HttpSession session) {
        var ctx = contextService.resolve(session);
        UUID tenantId = ctx.tenantId();
        UUID envId = ctx.environmentId();
        var ssp = edge.getObjectOrEmpty("/v1/reporting/oscal-ssp?tenantId=" + tenantId + "&environmentId=" + envId);
        if (ssp.isEmpty()) {
            ssp = Map.of(
                    "oscal-version", "1.1.2",
                    "tenantId", tenantId,
                    "environmentId", envId,
                    "note", "Start control-core Reporting module to populate live control crosswalk bindings."
            );
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"uacrf-oscal-1.1.2-ssp.json\"")
                .body(ssp);
    }
}
