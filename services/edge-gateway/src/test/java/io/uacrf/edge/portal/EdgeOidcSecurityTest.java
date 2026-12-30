package io.uacrf.edge.portal;

import com.sun.net.httpserver.HttpServer;
import io.uacrf.crypto.EnvelopeSigner;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "uacrf.ux.security.oidc-enabled=true",
        "uacrf.edge.security.jwt-enabled=true",
        "UACRF_OIDC_ISSUER_URI=http://127.0.0.1:8180/realms/uacrf"
})
class EdgeOidcSecurityTest {

    @TestConfiguration
    static class JwtDecoderConfig {
        @Bean
        JwtDecoder jwtDecoder() throws Exception {
            return NimbusJwtDecoder.withPublicKey(
                    EnvelopeSigner.generateEphemeralRsaKey("edge-oidc-jwt-test").toRSAPublicKey()
            ).build();
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClientRegistrationRepository clientRegistrations;

    @Autowired
    private OAuth2AuthorizedClientService authorizedClientService;

    @Test
    void enforcesOidcForPortalJwtForApiBlocksDevActorSwitchAndForwardsBearerJwt() throws Exception {
        // 1. Unauthenticated Portal access redirects to Keycloak OIDC login; API /v1/** returns 401
        mockMvc.perform(get("/"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/oauth2/authorization/keycloak"));

        mockMvc.perform(get("/v1/services"))
                .andExpect(status().isUnauthorized());

        // 2. Start lightweight local stub downstream server to verify Authorization: Bearer forwarding
        AtomicReference<String> capturedAuthHeader = new AtomicReference<>();
        AtomicReference<String> capturedActorHeader = new AtomicReference<>();
        HttpServer stubEdge = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        stubEdge.createContext("/", exchange -> {
            capturedAuthHeader.set(exchange.getRequestHeaders().getFirst("Authorization"));
            String actorHdr = exchange.getRequestHeaders().getFirst("X-UACRF-Actor-Id");
            if (actorHdr != null) {
                capturedActorHeader.set(actorHdr);
            }
            byte[] resp = "{}".getBytes(StandardCharsets.UTF_8);
            if ("GET".equalsIgnoreCase(exchange.getRequestMethod()) && exchange.getRequestURI().getPath().startsWith("/v1/")) {
                if (exchange.getRequestURI().getPath().contains("customer-journeys")
                        || exchange.getRequestURI().getPath().contains("services")
                        || exchange.getRequestURI().getPath().contains("agent-workloads")
                        || exchange.getRequestURI().getPath().contains("shared-resources")
                        || exchange.getRequestURI().getPath().contains("principals")) {
                    resp = "[]".getBytes(StandardCharsets.UTF_8);
                }
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (var os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        stubEdge.start();

        try {
            var oidcIdToken = new OidcIdToken(
                    "id-token-val",
                    Instant.now(),
                    Instant.now().plusSeconds(300),
                    Map.of(
                            "sub", "maya.chen",
                            "preferred_username", "maya.chen",
                            "name", "Maya Chen",
                            "tenant_id", "11111111-1111-7111-8111-111111111111",
                            "environment_id", "22222222-2222-7222-8222-222222222222",
                            "uacrf_actor_id", "33333333-3333-7333-8333-333333333303",
                            "roles", List.of("uacrf_service_owner", "uacrf_tenant_admin")
                    )
            );
            var oidcUser = new DefaultOidcUser(
                    List.of(new SimpleGrantedAuthority("ROLE_USER")),
                    oidcIdToken,
                    "preferred_username"
            );
            var auth = new OAuth2AuthenticationToken(oidcUser, oidcUser.getAuthorities(), "keycloak");
            var registration = clientRegistrations.findByRegistrationId("keycloak");
            var accessToken = new OAuth2AccessToken(
                    OAuth2AccessToken.TokenType.BEARER,
                    "keycloak-access-jwt-sample",
                    Instant.now(),
                    Instant.now().plusSeconds(300)
            );
            authorizedClientService.saveAuthorizedClient(
                    new OAuth2AuthorizedClient(registration, auth.getName(), accessToken),
                    auth
            );

            // Render authenticated React SPA home page & BFF bootstrap via OIDC session
            mockMvc.perform(get("/").with(authentication(auth)))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("id=\"root\"")));

            mockMvc.perform(get("/api/bootstrap").with(authentication(auth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.oidcAuthenticated").value(true))
                    .andExpect(jsonPath("$.actorName").value("Maya Chen"))
                    .andExpect(jsonPath("$.actorId").value("33333333-3333-7333-8333-333333333303"));

            // Missing CSRF token on state-changing POST is rejected with 403
            mockMvc.perform(post("/api/context/environment")
                            .with(authentication(auth))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"environmentId\":\"22222222-2222-7222-8222-222222222222\"}"))
                    .andExpect(status().isForbidden());

            // Environment switcher persists across session requests even when OIDC user carries default environment_id
            var oidcSession = new org.springframework.mock.web.MockHttpSession();
            mockMvc.perform(get("/api/bootstrap").session(oidcSession).with(authentication(auth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.environmentId").value("22222222-2222-7222-8222-222222222222"));

            mockMvc.perform(post("/api/context/environment")
                            .session(oidcSession)
                            .with(authentication(auth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"environmentId\":\"22222222-2222-7222-8222-222222222223\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.environmentId").value("22222222-2222-7222-8222-222222222223"));

            mockMvc.perform(get("/api/bootstrap").session(oidcSession).with(authentication(auth)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.environmentId").value("22222222-2222-7222-8222-222222222223"));

            // Dev actor switcher is strictly blocked even with valid CSRF when OIDC is enabled
            mockMvc.perform(post("/context/actor")
                            .with(authentication(auth))
                            .with(csrf())
                            .param("actorId", "33333333-3333-7333-8333-333333333301")
                            .param("actorName", "Luis Romero"))
                    .andExpect(status().isForbidden());

            mockMvc.perform(post("/api/context/actor")
                            .with(authentication(auth))
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"actorId\":\"33333333-3333-7333-8333-333333333301\",\"actorName\":\"Luis Romero\"}"))
                    .andExpect(status().isForbidden());

            // POST /logout without CSRF must be blocked (403)
            mockMvc.perform(post("/logout").with(authentication(auth)))
                    .andExpect(status().isForbidden());

            // POST /logout with CSRF performs RP-initiated OIDC logout (302 to Keycloak end_session)
            mockMvc.perform(post("/logout")
                            .with(authentication(auth))
                            .with(csrf()))
                    .andExpect(status().is3xxRedirection())
                    .andExpect(header().string("Location", containsString("http://127.0.0.1:8180/realms/uacrf/protocol/openid-connect/logout")))
                    .andExpect(header().string("Location", containsString("id_token_hint=id-token-val")))
                    .andExpect(header().string("Location", containsString("client_id=uacrf-ux")));

            // /logged-out is publicly accessible without re-triggering SSO login
            mockMvc.perform(get("/logged-out"))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Signed Out Safely")))
                    .andExpect(content().string(containsString("/oauth2/authorization/keycloak")));

            // SPA JSON POST /logout returns 200 JSON { logoutUrl } respecting reverse-proxy HTTPS headers
            mockMvc.perform(post("/logout")
                            .with(authentication(auth))
                            .with(csrf())
                            .header("Accept", MediaType.APPLICATION_JSON_VALUE)
                            .header("X-Forwarded-Proto", "https")
                            .header("Host", "146.235.236.199.sslip.io"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.logoutUrl", containsString("http://127.0.0.1:8180/realms/uacrf/protocol/openid-connect/logout")))
                    .andExpect(jsonPath("$.logoutUrl", containsString("id_token_hint=id-token-val")))
                    .andExpect(jsonPath("$.logoutUrl", containsString("post_logout_redirect_uri=https%3A%2F%2F146.235.236.199.sslip.io%2Flogged-out")));

            // Verify UacrfEdgeClient forwards Authorization: Bearer <accessToken> inside active OAuth2 context
            var provider = new org.springframework.beans.factory.ObjectProvider<OAuth2AuthorizedClientService>() {
                @Override public OAuth2AuthorizedClientService getObject(Object... args) { return authorizedClientService; }
                @Override public OAuth2AuthorizedClientService getIfAvailable() { return authorizedClientService; }
                @Override public OAuth2AuthorizedClientService getIfUnique() { return authorizedClientService; }
                @Override public OAuth2AuthorizedClientService getObject() { return authorizedClientService; }
            };
            var edgeClientWithOidc = new UacrfEdgeClient("http://127.0.0.1:" + stubEdge.getAddress().getPort(), provider);
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
            try {
                edgeClientWithOidc.postJson("/v1/services", UUID.fromString("33333333-3333-7333-8333-333333333303"), null, Map.of("ok", true));
                assertEquals("Bearer keycloak-access-jwt-sample", capturedAuthHeader.get());
                assertEquals("33333333-3333-7333-8333-333333333303", capturedActorHeader.get());
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        } finally {
            stubEdge.stop(0);
        }
    }
}
