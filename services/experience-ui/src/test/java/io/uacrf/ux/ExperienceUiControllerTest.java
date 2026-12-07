package io.uacrf.ux;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(
        controllers = PortalController.class,
        excludeAutoConfiguration = {
                org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration.class,
                org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration.class
        }
)
class ExperienceUiControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UacrfEdgeClient edgeClient;

    @Test
    void rendersOverviewAndDirectNavigationRoutes() throws Exception {
        when(edgeClient.getList(anyString(), any())).thenReturn(List.of());
        when(edgeClient.getObjectOrEmpty(anyString())).thenReturn(java.util.Map.of());

        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("overview"));

        mockMvc.perform(get("/journeys"))
                .andExpect(status().isOk())
                .andExpect(view().name("journeys"));

        mockMvc.perform(get("/agents"))
                .andExpect(status().isOk())
                .andExpect(view().name("agents"));

        mockMvc.perform(get("/dependencies"))
                .andExpect(status().isOk())
                .andExpect(view().name("dependencies"));

        mockMvc.perform(get("/ai-dependencies"))
                .andExpect(status().isOk())
                .andExpect(view().name("ai-dependencies"));

        mockMvc.perform(get("/evidence"))
                .andExpect(status().isOk())
                .andExpect(view().name("evidence"));

        mockMvc.perform(get("/settings/connections"))
                .andExpect(status().isOk())
                .andExpect(view().name("connections"));

        mockMvc.perform(get("/assess"))
                .andExpect(status().isOk())
                .andExpect(view().name("assess"));

        mockMvc.perform(get("/assess/aaaa1111-1111-7111-8111-111111111101/report"))
                .andExpect(status().isOk())
                .andExpect(view().name("assess-report"));

        mockMvc.perform(get("/control"))
                .andExpect(status().isOk())
                .andExpect(view().name("control"));

        mockMvc.perform(get("/recover"))
                .andExpect(status().isOk())
                .andExpect(view().name("recover"));

        mockMvc.perform(get("/knowledge"))
                .andExpect(status().isOk())
                .andExpect(view().name("knowledge"));

        mockMvc.perform(get("/advisory"))
                .andExpect(status().isOk())
                .andExpect(view().name("advisory"));

        mockMvc.perform(get("/assurance"))
                .andExpect(status().isOk())
                .andExpect(view().name("assurance"));

        mockMvc.perform(get("/compute"))
                .andExpect(status().isOk())
                .andExpect(view().name("compute"));

        mockMvc.perform(get("/models"))
                .andExpect(status().isOk())
                .andExpect(view().name("models"));

        mockMvc.perform(get("/orchestration"))
                .andExpect(status().isOk())
                .andExpect(view().name("orchestration"));

        mockMvc.perform(get("/settings/admin-suite"))
                .andExpect(status().isOk())
                .andExpect(view().name("admin-suite"));
    }

    @Test
    void pollsLiveCloudInventoryAndGcpRuntimeTelemetryFromConnectionsPage() throws Exception {
        when(edgeClient.postJson(eq("/v1/inventory/poll"), any(), any(), any()))
                .thenReturn(java.util.Map.of("assetsNormalized", 5, "edges", List.of("e1", "e2")));
        when(edgeClient.postJson(eq("/v1/telemetry/poll/gcp"), any(), any(), any()))
                .thenReturn(java.util.Map.of("metricsCount", 2, "logsCount", 3));

        mockMvc.perform(post("/settings/connections/poll-cloud")
                        .param("provider", "GCP")
                        .param("scopeFilter", "*")
                        .param("includeRuntimeTelemetry", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/telemetry/poll/aws"), any(), any(), any()))
                .thenReturn(java.util.Map.of("metricsCount", 3, "logsCount", 2));

        mockMvc.perform(post("/settings/connections/poll-cloud")
                        .param("provider", "AWS")
                        .param("scopeFilter", "*")
                        .param("includeRuntimeTelemetry", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/telemetry/poll/azure"), any(), any(), any()))
                .thenReturn(java.util.Map.of("metricsCount", 2, "logsCount", 1));

        mockMvc.perform(post("/settings/connections/poll-cloud")
                        .param("provider", "AZURE")
                        .param("scopeFilter", "*")
                        .param("includeRuntimeTelemetry", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/telemetry/poll/oci"), any(), any(), any()))
                .thenReturn(java.util.Map.of("metricsCount", 1, "logsCount", 2));

        mockMvc.perform(post("/settings/connections/poll-cloud")
                        .param("provider", "OCI")
                        .param("scopeFilter", "*")
                        .param("includeRuntimeTelemetry", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/telemetry/stream-policy"), any(), any(), any()))
                .thenReturn(java.util.Map.of("streamMode", "CONTINUOUS_STREAM", "pollIntervalSeconds", 30));

        mockMvc.perform(post("/settings/connections/stream-policy")
                        .param("continuousEnabled", "true")
                        .param("pollIntervalSeconds", "30")
                        .param("enabledProviders", "GCP,AWS,AZURE,OCI"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/telemetry/stream-policy/tick?tenantId=11111111-1111-7111-8111-111111111111&environmentId=22222222-2222-7222-8222-222222222222&force=false"), any(), any(), any()))
                .thenReturn(java.util.Map.of("summary", "Executed cycle"));

        mockMvc.perform(post("/settings/connections/stream-policy/tick"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/recovery/live-mode"), any(), any(), any()))
                .thenReturn(java.util.Map.of("effectiveMode", "DRY_RUN_SIMULATED", "tenantToggleEnabled", true));

        mockMvc.perform(post("/recover/live-mode").param("enabled", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/recover"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.getList(eq("/v1/control/evaluations?tenantId=11111111-1111-7111-8111-111111111111&environmentId=22222222-2222-7222-8222-222222222222"), eq(java.util.Map.class)))
                .thenReturn(java.util.List.of(java.util.Map.of("serviceCanonicalId", "urn:uacrf:svc:checkout", "riskState", "NORMAL", "observedSliValue", "99.7%")));
        when(edgeClient.postJson(eq("/v1/recovery/executions/bbbb1111-1111-7111-8111-111111111101/confirm-manual"), any(), any(), any()))
                .thenReturn(java.util.Map.of("hitlStatus", "HUMAN_CONFIRMED_VERIFIED"));

        mockMvc.perform(post("/recover/executions/bbbb1111-1111-7111-8111-111111111101/confirm")
                        .param("serviceCanonicalId", "urn:uacrf:svc:checkout")
                        .param("outcome", "EXECUTED_AND_VERIFIED")
                        .param("verificationNotes", "Executed rollback in AWS console"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/recover"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/advisory/runs"), any(), any(), any()))
                .thenReturn(java.util.Map.of("producerRole", "Evidence assistant (GOOGLE_VERTEX)"));

        mockMvc.perform(post("/advisory/runs")
                        .param("caseCode", "AR-GCP-01")
                        .param("contextRef", "GR-1044")
                        .param("queryPrompt", "Summarize sandbox readiness"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/advisory"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(eq("/v1/advisory/runs/coordinated"), any(), any(), any()))
                .thenReturn(java.util.Map.of("producerRole", "Coordinated 3-Role Pipeline (DETERMINISTIC_GROUNDED)"));

        mockMvc.perform(post("/advisory/runs")
                        .param("caseCode", "AR-COORD-01")
                        .param("contextRef", "GR-1044")
                        .param("mode", "coordinated")
                        .param("queryPrompt", "Run coordinated SPOF readiness evaluation"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/advisory"))
                .andExpect(flash().attributeExists("flashSuccess"));
    }

    @Test
    void registersMultiAccountMultiRegionConnectionFromConnectionsPage() throws Exception {
        when(edgeClient.postJson(eq("/v1/connections"), any(), any(), any()))
                .thenReturn(java.util.Map.of("connectionId", "cccccccc-3333-7333-8333-333333333333"));

        mockMvc.perform(post("/settings/connections/create")
                        .param("connectionName", "AWS Payments Prod")
                        .param("provider", "AWS")
                        .param("externalAccountId", "111122223333")
                        .param("regions", "us-east-1,us-west-2")
                        .param("roleArnOrProfile", "arn:aws:iam::111122223333:role/uacrf-ro")
                        .param("continuousEnabled", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashSuccess"));
    }

    @Test
    void rendersWcagLandmarksSkipLinksAndMultiAccountFormElements() throws Exception {
        when(edgeClient.getList(anyString(), any())).thenReturn(List.of());
        when(edgeClient.getObjectOrEmpty(anyString())).thenReturn(java.util.Map.of());

        mockMvc.perform(get("/settings/connections"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("href=\"#main-content\""),
                        org.hamcrest.Matchers.containsString("aria-label=\"Primary navigation\""),
                        org.hamcrest.Matchers.containsString("id=\"connAccount\""),
                        org.hamcrest.Matchers.containsString("id=\"connRegions\""),
                        org.hamcrest.Matchers.containsString("id=\"connRole\""),
                        org.hamcrest.Matchers.containsString("/settings/connections/stream-policy"),
                        org.hamcrest.Matchers.containsString("/settings/connections/create")
                )));
    }

    @Test
    void supportsPostMvpUiRoutesAndWorkflows() throws Exception {
        when(edgeClient.getList(anyString(), any())).thenReturn(List.of());
        when(edgeClient.getObjectOrEmpty(anyString())).thenReturn(java.util.Map.of());

        mockMvc.perform(get("/evidence/quality")).andExpect(status().isOk()).andExpect(view().name("evidence"));
        mockMvc.perform(get("/control/approvals")).andExpect(status().isOk()).andExpect(view().name("control"));
        mockMvc.perform(get("/advisory/setup")).andExpect(status().isOk()).andExpect(view().name("advisory-setup"));
        mockMvc.perform(get("/experiments")).andExpect(status().isOk()).andExpect(view().name("experiments"));
        mockMvc.perform(get("/settings/webhooks")).andExpect(status().isOk()).andExpect(view().name("webhooks"));
        mockMvc.perform(get("/settings/roles")).andExpect(status().isOk()).andExpect(view().name("access"));
        mockMvc.perform(get("/settings/audit")).andExpect(status().isOk()).andExpect(view().name("access"));

        mockMvc.perform(get("/control/export"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("uacrf-control-timeline-snapshot.json")));

        mockMvc.perform(get("/events/stream"))
                .andExpect(status().isOk());

        when(edgeClient.postJson(eq("/v1/reporting/webhooks"), any(), any(), any()))
                .thenReturn(java.util.Map.of("webhookId", "99941111-1111-7111-8111-111111111199"));
        mockMvc.perform(post("/settings/webhooks")
                        .param("subscriptionName", "Ops Sink")
                        .param("targetUrl", "https://hooks.customer.example/uacrf")
                        .param("eventTypes", "uacrf.risk.state_changed"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/webhooks"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(org.mockito.ArgumentMatchers.contains("/v1/advisory/findings/"), any(), any(), any()))
                .thenReturn(java.util.Map.of("status", "UPDATED"));
        mockMvc.perform(post("/advisory/findings/bulk-review")
                        .param("findingIds", "11111111-1111-7111-8111-111111111101", "11111111-1111-7111-8111-111111111102")
                        .param("decision", "KEEP_FOR_REVIEW")
                        .param("rationale", "Requires compatibility check"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/advisory"))
                .andExpect(flash().attributeExists("flashSuccess"));

        mockMvc.perform(get("/settings/admin-suite/erp-export"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("uacrf-erp-pnl.csv")));

        mockMvc.perform(get("/settings/admin-suite/oscal-ssp"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.containsString("uacrf-oscal-1.1.2-ssp.json")));

        when(edgeClient.postJson(org.mockito.ArgumentMatchers.contains("/v1/reporting/engagements"), any(), any(), any()))
                .thenReturn(java.util.Map.of("engagementId", "99951111-1111-7111-8111-111111111199"));
        mockMvc.perform(post("/settings/admin-suite/engagements")
                        .param("accountName", "Acme Corp")
                        .param("targetSegment", "Finance")
                        .param("buyerName", "VP Platform")
                        .param("championName", "SRE Lead")
                        .param("fundedProblem", "Resilience")
                        .param("criticalJourneyName", "Place Order")
                        .param("raciOwner", "Maya")
                        .param("raciDependency", "Daniel")
                        .param("raciAccess", "SecOps")
                        .param("raciEvidence", "Luis")
                        .param("raciValidation", "SRE")
                        .param("raciApproval", "CISO"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/admin-suite"))
                .andExpect(flash().attributeExists("flashSuccess"));

        mockMvc.perform(get("/setup"))
                .andExpect(status().isOk())
                .andExpect(view().name("setup"));

        mockMvc.perform(post("/context/environment")
                        .param("environmentId", "22222222-2222-7222-8222-222222222223"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(org.mockito.ArgumentMatchers.contains("/environments"), any(), any(), any()))
                .thenReturn(java.util.Map.of("environmentId", "22222222-2222-7222-8222-222222222299"));
        mockMvc.perform(post("/environments")
                        .param("name", "Fresh Staging")
                        .param("envClass", "STAGING"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/setup"))
                .andExpect(flash().attributeExists("flashSuccess"));
    }

    @Test
    void blocksSampleLoadAndFlushInProductionEnvironment() throws Exception {
        String prodId = "22222222-2222-7222-8222-222222222223";
        when(edgeClient.getList(org.mockito.ArgumentMatchers.contains("/environments"), any())).thenReturn(List.of(
                java.util.Map.of("environmentId", prodId, "name", "Production Boundary", "production", true)
        ));
        when(edgeClient.getList(org.mockito.ArgumentMatchers.contains("/v1/principals"), any())).thenReturn(List.of());
        when(edgeClient.getObjectOrEmpty(anyString())).thenReturn(java.util.Map.of());

        mockMvc.perform(post("/settings/connections/sample-scenario")
                        .sessionAttr("environmentId", java.util.UUID.fromString(prodId)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashError"));

        mockMvc.perform(post("/settings/connections/flush-sandbox")
                        .sessionAttr("environmentId", java.util.UUID.fromString(prodId)))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/connections"))
                .andExpect(flash().attributeExists("flashError"));

        mockMvc.perform(get("/settings/billing"))
                .andExpect(status().isOk())
                .andExpect(view().name("billing"));

        mockMvc.perform(post("/settings/billing/subscription")
                        .param("skuCode", "SKU-CONTROL")
                        .param("editionCode", "ED-CUST-CLOUD")
                        .param("billingCycle", "ANNUAL")
                        .param("billingEmail", "finance@acme.example")
                        .param("autoErpSync", "true"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/billing"))
                .andExpect(flash().attributeExists("flashSuccess"));

        mockMvc.perform(post("/settings/billing/gateway-config")
                        .param("stripeMode", "STRIPE_TEST")
                        .param("testApiKey", "sk_test_51MvcMockKey1234")
                        .param("testWebhookSecret", "whsec_mvc_test_5678")
                        .param("liveApiKey", "sk_live_51MvcMockKey9999")
                        .param("liveWebhookSecret", "whsec_mvc_live_0000")
                        .param("publicBaseUrl", "http://localhost:8081"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/billing"))
                .andExpect(flash().attributeExists("flashSuccess"));

        mockMvc.perform(post("/settings/access/invites")
                        .param("inviteKind", "TEAMMATE")
                        .param("email", "sre@acme.example")
                        .param("displayName", "Sam SRE")
                        .param("suggestedRole", "RESILIENCE_OPERATOR"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/access"))
                .andExpect(flash().attributeExists("flashSuccess"));

        mockMvc.perform(post("/settings/webhooks/oncall-freeze")
                        .param("provider", "PAGERDUTY")
                        .param("freezeActive", "true")
                        .param("activeIncidentRef", "INC-44")
                        .param("oncallPrimaryEmail", "oncall@acme.example")
                        .param("reason", "P1 freeze test"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/webhooks"))
                .andExpect(flash().attributeExists("flashSuccess"));

        when(edgeClient.postJson(org.mockito.ArgumentMatchers.eq("/v1/services"), any(), any(), any()))
                .thenReturn(java.util.Map.of("canonicalId", "urn:uacrf:svc:inventory-api"));
        mockMvc.perform(post("/services")
                        .param("name", "inventory-api")
                        .param("domain", "commerce")
                        .param("criticality", "P1")
                        .param("ownerId", "33333333-3333-7333-8333-333333333303")
                        .param("canonicalId", "urn:uacrf:svc:inventory-api")
                        .param("promoteProvider", "AWS")
                        .param("promoteResourceIds", "urn:uacrf:cloud:aws:arn-eks-inv"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/services"))
                .andExpect(flash().attributeExists("flashSuccess"));

        // Non-hard-wired Control Fleet Heatmap lookup: prefix normalization + real catalog journey capability fallback
        java.util.UUID retailSvcId = java.util.UUID.fromString("aaaaaaaa-1111-7111-8111-111111111101");
        java.util.UUID cartsSvcId = java.util.UUID.fromString("aaaaaaaa-1111-7111-8111-111111111102");
        java.util.UUID ordersSvcId = java.util.UUID.fromString("aaaaaaaa-1111-7111-8111-111111111103");
        java.util.UUID checkoutJourneyId = java.util.UUID.fromString("bbbbbbbb-1111-7111-8111-111111111101");
        when(edgeClient.getList(org.mockito.ArgumentMatchers.contains("/v1/services"), any())).thenReturn(List.of(
                java.util.Map.of("serviceId", retailSvcId.toString(), "canonicalId", "service:retail-ui", "name", "retail-ui", "domain", "AWS", "criticality", "P1"),
                java.util.Map.of("serviceId", cartsSvcId.toString(), "canonicalId", "service:carts", "name", "carts", "domain", "AWS", "criticality", "P1"),
                java.util.Map.of("serviceId", ordersSvcId.toString(), "canonicalId", "service:orders", "name", "orders", "domain", "AWS", "criticality", "P1")
        ));
        when(edgeClient.getList(org.mockito.ArgumentMatchers.contains("/v1/control/evaluations"), any())).thenReturn(List.of(
                java.util.Map.of("serviceCanonicalId", "urn:uacrf:service:retail-ui", "serviceName", "AWS Retail Store Sample App",
                        "journeyName", "Checkout", "riskState", "NORMAL", "observedSliValue", 99.7, "ownerName", "Chaos Workbench")
        ));
        when(edgeClient.getList(org.mockito.ArgumentMatchers.contains("/v1/customer-journeys"), any())).thenReturn(
                List.of(java.util.Map.of("journeyId", checkoutJourneyId.toString(), "name", "Checkout (AWS Retail Store Sample App)"))
        );
        when(edgeClient.getObjectOrEmpty(org.mockito.ArgumentMatchers.contains("/v1/customer-journeys/" + checkoutJourneyId)))
                .thenReturn(java.util.Map.<String, Object>of(
                        "journey", java.util.Map.<String, Object>of("journeyId", checkoutJourneyId.toString(), "name", "Checkout (AWS Retail Store Sample App)"),
                        "capabilities", List.<java.util.Map<String, Object>>of(java.util.Map.of("capabilityKind", "SERVICE", "targetId", cartsSvcId.toString()))
                ));

        mockMvc.perform(get("/control").param("service", "service:carts"))
                .andExpect(status().isOk())
                .andExpect(view().name("control"))
                .andExpect(model().attribute("fleetSummary", org.hamcrest.Matchers.hasEntry("normal", 1)))
                .andExpect(model().attribute("fleetSummary", org.hamcrest.Matchers.hasEntry("unknown", 2)))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Checkout (AWS Retail Store Sample App)")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("Unmapped (link)")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("No Control Evaluation in This Environment Yet")));
    }
}
