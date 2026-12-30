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

    @GetMapping(value = "/logged-out", produces = MediaType.TEXT_HTML_VALUE)
    @ResponseBody
    public ResponseEntity<String> loggedOutPage() {
        String html = """
                <!doctype html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>Signed Out · UACRF Control Plane</title>
                  <link rel="icon" type="image/svg+xml" href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 32 32'%3E%3Crect width='32' height='32' rx='8' fill='%23059669'/%3E%3Ctext x='16' y='22' text-anchor='middle' font-family='sans-serif' font-size='18' font-weight='bold' fill='%23ffffff'%3EU%3C/text%3E%3C/svg%3E" />
                  <style>
                    body {
                      margin: 0;
                      min-height: 100vh;
                      display: flex;
                      align-items: center;
                      justify-content: center;
                      padding: 1.5rem;
                      background-color: #f8fafc;
                      background-image:
                        radial-gradient(circle at top center, rgba(16, 185, 129, 0.08), transparent 45%),
                        linear-gradient(to right, rgba(15, 23, 42, 0.035) 1px, transparent 1px),
                        linear-gradient(to bottom, rgba(15, 23, 42, 0.035) 1px, transparent 1px);
                      background-size: 100% 100%, 36px 36px, 36px 36px;
                      color: #0f172a;
                      font-family: -apple-system, BlinkMacSystemFont, "SF Pro Text", "Inter", "Segoe UI", Roboto, sans-serif;
                      -webkit-font-smoothing: antialiased;
                    }
                    .shell { width: 100%; max-width: 460px; }
                    .brand { display: flex; flex-direction: column; align-items: center; gap: 7px; margin-bottom: 22px; text-align: center; }
                    .badge {
                      width: 40px; height: 40px; border-radius: 12px;
                      display: inline-flex; align-items: center; justify-content: center;
                      background: linear-gradient(135deg, #10b981 0%, #059669 100%);
                      color: #ffffff; font-weight: 900; font-size: 18px;
                      box-shadow: 0 8px 20px -6px rgba(5, 150, 105, 0.45);
                    }
                    .brand-title { font-size: 18px; font-weight: 800; letter-spacing: -0.02em; }
                    .brand-sub { font-size: 10.5px; font-weight: 700; letter-spacing: 0.11em; color: #059669; text-transform: uppercase; }
                    .card {
                      background: #ffffff;
                      border: 1px solid #e2e8f0;
                      border-radius: 16px;
                      box-shadow: 0 20px 44px -22px rgba(15, 23, 42, 0.16), 0 4px 14px -4px rgba(15, 23, 42, 0.06);
                      padding: 36px;
                    }
                    h1 { margin: 0 0 8px 0; font-size: 20px; font-weight: 700; letter-spacing: -0.02em; }
                    p { margin: 0 0 20px 0; font-size: 14px; line-height: 1.55; color: #475569; }
                    .btn {
                      display: inline-flex; align-items: center; justify-content: center;
                      width: 100%; box-sizing: border-box;
                      min-height: 46px; border-radius: 10px;
                      background: #059669; color: #ffffff; text-decoration: none;
                      font-size: 14px; font-weight: 600;
                      box-shadow: 0 6px 16px -6px rgba(5, 150, 105, 0.45);
                    }
                    .btn:hover { background: #047857; }
                    .foot {
                      margin-top: 20px; padding-top: 16px; border-top: 1px solid #f1f5f9;
                      text-align: center; font-size: 11px; color: #64748b;
                    }
                  </style>
                </head>
                <body>
                  <main class="shell">
                    <div class="brand">
                      <span class="badge" aria-hidden="true">U</span>
                      <div class="brand-title">UACRF Control Plane</div>
                      <div class="brand-sub">Zero-Assumption Resilience &middot; Enterprise Identity</div>
                    </div>
                    <section class="card">
                      <h1>Signed Out Safely</h1>
                      <p>Your local Control Plane session and Keycloak SSO session have both been terminated cleanly.</p>
                      <a class="btn" href="/oauth2/authorization/keycloak">Sign In with SSO</a>
                      <div class="foot">OAuth2 PKCE (S256) &middot; Audit-Logged Access &middot; No Local Dev Fallback</div>
                    </section>
                  </main>
                </body>
                </html>
                """;
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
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
