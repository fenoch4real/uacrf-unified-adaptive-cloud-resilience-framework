package io.uacrf.edge.portal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(
        controllers = {PortalController.class, PortalApiController.class, PortalContextService.class},
        excludeAutoConfiguration = {
                org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration.class,
                org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration.class
        }
)
class PortalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UacrfEdgeClient edgeClient;

    @Test
    void rendersReactSpaEntrypointsAcrossAllWorkspaceRoutes() throws Exception {
        when(edgeClient.getList(anyString(), any())).thenReturn(List.of());
        when(edgeClient.getObjectOrEmpty(anyString())).thenReturn(Map.of());

        List<String> spaRoutes = List.of(
                "/", "/setup", "/journeys", "/services", "/agents", "/resources",
                "/dependencies", "/ai-dependencies", "/evidence", "/evidence/quality",
                "/settings/connections", "/settings/access", "/settings/roles", "/settings/audit",
                "/settings/webhooks", "/settings/billing", "/settings/admin-suite",
                "/assess", "/assess/aaaa1111-1111-7111-8111-111111111101/report",
                "/control", "/control/approvals", "/recover", "/knowledge",
                "/advisory", "/advisory/setup", "/assurance", "/compute", "/models",
                "/orchestration", "/experiments", "/help"
        );

        for (String route : spaRoutes) {
            mockMvc.perform(get(route))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                    .andExpect(content().string(containsString("id=\"root\"")));
        }

        // Verify JSON BFF bootstrap & page data endpoints
        mockMvc.perform(get("/api/bootstrap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").exists())
                .andExpect(jsonPath("$.environmentId").exists());

        mockMvc.perform(get("/api/pages/control"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fleetSummary").exists());

        mockMvc.perform(get("/api/pages/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valueSummary").exists())
                .andExpect(jsonPath("$.sectorProfile").exists())
                .andExpect(jsonPath("$.policyStatus").exists())
                .andExpect(jsonPath("$.learningItems").isArray())
                .andExpect(jsonPath("$.adaptations").isArray());

        // Verify CSV & OSCAL exports remain directly downloadable
        mockMvc.perform(get("/settings/admin-suite/erp-export"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("uacrf-erp-pnl.csv")));

        mockMvc.perform(get("/settings/admin-suite/oscal-ssp"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("uacrf-oscal-1.1.2-ssp.json")));

        // Verify CSRF-protected environment context switch works cleanly
        mockMvc.perform(post("/api/context/environment")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"environmentId\":\"22222222-2222-7222-8222-222222222223\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.environmentId").value("22222222-2222-7222-8222-222222222223"));
    }

    @Test
    void filtersInactiveEphemeralTestEnvironmentsWhileKeepingCoreAndActiveEnvironments() throws Exception {
        when(edgeClient.getObjectOrEmpty(anyString())).thenReturn(Map.of());
        when(edgeClient.getList(anyString(), any())).thenAnswer(inv -> {
            String path = inv.getArgument(0, String.class);
            if (path.contains("/environments")) {
                return List.of(
                        Map.of("environmentId", "11111111-1111-7111-8111-111111111199", "name", "JourneyE2E 1798564342244", "envClass", "DEV", "production", false),
                        Map.of("environmentId", "11111111-1111-7111-8111-111111111198", "name", "ReviewE2E 1798564343748", "envClass", "DEV", "production", false),
                        Map.of("environmentId", "22222222-2222-7222-8222-222222222222", "name", "Nonproduction Lab", "envClass", "STAGING", "production", false),
                        Map.of("environmentId", "22222222-2222-7222-8222-222222222223", "name", "Production Boundary", "envClass", "PRODUCTION", "production", true),
                        Map.of("environmentId", "44444444-4444-7444-8444-444444444444", "name", "FinServ Europe", "envClass", "PRODUCTION", "production", true)
                );
            }
            return List.of();
        });

        mockMvc.perform(get("/api/bootstrap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.environments.length()").value(3))
                .andExpect(jsonPath("$.environments[0].name").value("Production Boundary"))
                .andExpect(jsonPath("$.environments[1].name").value("Nonproduction Lab"))
                .andExpect(jsonPath("$.environments[2].name").value("FinServ Europe"));
    }
}
