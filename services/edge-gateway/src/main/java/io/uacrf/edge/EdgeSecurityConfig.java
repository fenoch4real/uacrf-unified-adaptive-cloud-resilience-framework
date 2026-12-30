package io.uacrf.edge;

import io.uacrf.crypto.CanonicalJson;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.csrf.CsrfTokenRequestHandler;
import org.springframework.security.web.csrf.XorCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Dual Ordered Security Configuration for unified EDGE01 Gateway & Operator Portal (:8080):
 * - @Order(1): Stateless /v1/** API chain (Bearer JWT + tight frame-ancestors 'none' headers)
 * - @Order(2): Interactive Portal & /api/** chain (OIDC PKCE login + XOR SPA CSRF cookies)
 */
@Configuration
public class EdgeSecurityConfig {

    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            @Value("${uacrf.edge.security.jwt-enabled:false}") boolean jwtEnabled) throws Exception {

        http.securityMatcher("/v1/**")
                .csrf(AbstractHttpConfigurer::disable)
                .headers(headers -> headers
                        .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'self'; frame-ancestors 'none'"))
                        .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                        .frameOptions(frame -> frame.deny())
                );

        if (jwtEnabled) {
            http.authorizeHttpRequests(auth -> auth
                    .requestMatchers(
                            "/v1/reporting/billing/stripe-webhook",
                            "/v1/tenants/signup",
                            "/v1/policy/chatops/approve"
                    ).permitAll()
                    .anyRequest().authenticated()
            ).oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()));
        } else {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }

        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain portalSecurityFilterChain(
            HttpSecurity http,
            @Value("${uacrf.ux.security.oidc-enabled:false}") boolean oidcEnabled,
            @Value("${uacrf.ux.security.end-session-uri:}") String explicitEndSessionUri,
            ObjectProvider<ClientRegistrationRepository> clientRegistrations) throws Exception {

        http.headers(headers -> headers
                .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .frameOptions(frame -> frame.sameOrigin())
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                        "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; " +
                        "img-src 'self' data:; font-src 'self' data:; connect-src 'self'"))
        );

        http.csrf(csrf -> csrf
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler())
        ).addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class);

        if (oidcEnabled) {
            ClientRegistrationRepository repo = clientRegistrations.getIfAvailable();
            http.authorizeHttpRequests(auth -> auth
                            .requestMatchers("/actuator/health", "/actuator/info", "/assets/**", "/css/**",
                                    "/favicon.svg", "/oauth2/**", "/login/**", "/logged-out").permitAll()
                            .anyRequest().authenticated()
                    )
                    .oauth2Login(oauth2 -> {
                        if (repo != null) {
                            DefaultOAuth2AuthorizationRequestResolver resolver =
                                    new DefaultOAuth2AuthorizationRequestResolver(repo, "/oauth2/authorization");
                            resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
                            oauth2.authorizationEndpoint(end -> end.authorizationRequestResolver(resolver));
                        }
                    })
                    .logout(logout -> logout
                            .logoutUrl("/logout")
                            .invalidateHttpSession(true)
                            .clearAuthentication(true)
                            .deleteCookies("JSESSIONID")
                            .logoutSuccessHandler(new OidcRpLogoutSuccessHandler(repo, explicitEndSessionUri)));
        } else {
            http.authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }

        return http.build();
    }

    static final class OidcRpLogoutSuccessHandler implements LogoutSuccessHandler {
        private static final String OIDC_AUTH_SUFFIX = "/protocol/openid-connect/auth";
        private static final String OIDC_LOGOUT_SUFFIX = "/protocol/openid-connect/logout";
        private final ClientRegistrationRepository clientRegistrations;
        private final String explicitEndSessionUri;

        OidcRpLogoutSuccessHandler(ClientRegistrationRepository clientRegistrations, String explicitEndSessionUri) {
            this.clientRegistrations = clientRegistrations;
            this.explicitEndSessionUri = explicitEndSessionUri;
        }

        @Override
        public void onLogoutSuccess(
                HttpServletRequest request, HttpServletResponse response, Authentication authentication)
                throws IOException {
            String targetUrl = resolveLogoutTargetUrl(request, authentication);
            String accept = request.getHeader("Accept");
            if (StringUtils.hasText(accept) && accept.contains(MediaType.APPLICATION_JSON_VALUE)) {
                response.setStatus(HttpServletResponse.SC_OK);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.getWriter().write(CanonicalJson.toJson(Map.of("logoutUrl", targetUrl)));
                response.getWriter().flush();
                return;
            }
            response.sendRedirect(targetUrl);
        }

        String resolveLogoutTargetUrl(HttpServletRequest request, Authentication authentication) {
            ClientRegistration reg = resolveClientRegistration(authentication);
            String endSessionUri = resolveEndSessionUri(reg, explicitEndSessionUri);
            if (!StringUtils.hasText(endSessionUri)) {
                return "/";
            }
            StringBuilder query = new StringBuilder();
            if (authentication instanceof OAuth2AuthenticationToken oauth
                    && oauth.getPrincipal() instanceof OidcUser oidcUser
                    && oidcUser.getIdToken() != null
                    && StringUtils.hasText(oidcUser.getIdToken().getTokenValue())) {
                appendQueryParam(query, "id_token_hint", oidcUser.getIdToken().getTokenValue());
            }
            if (reg != null && StringUtils.hasText(reg.getClientId())) {
                appendQueryParam(query, "client_id", reg.getClientId());
            }
            appendQueryParam(query, "post_logout_redirect_uri", resolvePostLogoutRedirectUri(request));
            String sep = endSessionUri.contains("?") ? "&" : "?";
            return query.length() > 0 ? endSessionUri + sep + query : endSessionUri;
        }

        private ClientRegistration resolveClientRegistration(Authentication authentication) {
            if (clientRegistrations == null) {
                return null;
            }
            if (authentication instanceof OAuth2AuthenticationToken oauth
                    && StringUtils.hasText(oauth.getAuthorizedClientRegistrationId())) {
                ClientRegistration match = clientRegistrations.findByRegistrationId(oauth.getAuthorizedClientRegistrationId());
                if (match != null) {
                    return match;
                }
            }
            return clientRegistrations.findByRegistrationId("keycloak");
        }

        private static String resolveEndSessionUri(ClientRegistration reg, String explicitUri) {
            if (StringUtils.hasText(explicitUri)) {
                return explicitUri.trim();
            }
            if (reg == null) {
                return null;
            }
            String authUri = reg.getProviderDetails().getAuthorizationUri();
            if (StringUtils.hasText(authUri) && authUri.endsWith(OIDC_AUTH_SUFFIX)) {
                return authUri.substring(0, authUri.length() - OIDC_AUTH_SUFFIX.length()) + OIDC_LOGOUT_SUFFIX;
            }
            Object meta = reg.getProviderDetails().getConfigurationMetadata().get("end_session_endpoint");
            return meta != null && StringUtils.hasText(meta.toString()) ? meta.toString().trim() : null;
        }

        private static String resolvePostLogoutRedirectUri(HttpServletRequest request) {
            String forwardedProto = firstHeaderToken(request.getHeader("X-Forwarded-Proto"));
            String forwardedHost = firstHeaderToken(request.getHeader("X-Forwarded-Host"));
            String host = StringUtils.hasText(forwardedHost) ? forwardedHost : firstHeaderToken(request.getHeader("Host"));
            if (StringUtils.hasText(host)) {
                String scheme = StringUtils.hasText(forwardedProto) ? forwardedProto : request.getScheme();
                return scheme + "://" + host + "/logged-out";
            }
            return ServletUriComponentsBuilder.fromCurrentContextPath().path("/logged-out").build().toUriString();
        }

        private static String firstHeaderToken(String raw) {
            if (!StringUtils.hasText(raw)) {
                return null;
            }
            int comma = raw.indexOf(',');
            return (comma >= 0 ? raw.substring(0, comma) : raw).trim();
        }

        private static void appendQueryParam(StringBuilder query, String name, String value) {
            if (!StringUtils.hasText(value)) {
                return;
            }
            if (query.length() > 0) {
                query.append('&');
            }
            query.append(URLEncoder.encode(name, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
        }
    }

    static final class SpaCsrfTokenRequestHandler implements CsrfTokenRequestHandler {
        private final CsrfTokenRequestHandler plain = new CsrfTokenRequestAttributeHandler();
        private final CsrfTokenRequestHandler xor = new XorCsrfTokenRequestAttributeHandler();

        @Override
        public void handle(HttpServletRequest request, HttpServletResponse response, Supplier<CsrfToken> csrfToken) {
            this.xor.handle(request, response, csrfToken);
            csrfToken.get();
        }

        @Override
        public String resolveCsrfTokenValue(HttpServletRequest request, CsrfToken csrfToken) {
            String headerValue = request.getHeader(csrfToken.getHeaderName());
            return (StringUtils.hasText(headerValue) ? this.plain : this.xor).resolveCsrfTokenValue(request, csrfToken);
        }
    }

    static final class CsrfCookieFilter extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(
                HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
                throws ServletException, IOException {
            CsrfToken csrfToken = (CsrfToken) request.getAttribute("_csrf");
            if (csrfToken != null) {
                csrfToken.getToken();
            }
            filterChain.doFilter(request, response);
        }
    }
}
