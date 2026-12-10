package io.uacrf.ux;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

/**
 * Enterprise OIDC Security Configuration for UX01 Portal.
 * When uacrf.ux.security.oidc-enabled=true (production Helm default), enforces Keycloak/corporate
 * OAuth2 Authorization Code + PKCE login and blocks spoofing via the dev actor switcher.
 */
@Configuration
public class UxSecurityConfig {

    @Bean
    public SecurityFilterChain uxSecurityFilterChain(
            HttpSecurity http,
            @Value("${uacrf.ux.security.oidc-enabled:false}") boolean oidcEnabled,
            ObjectProvider<ClientRegistrationRepository> clientRegistrations) throws Exception {

        http.headers(headers -> headers
                .referrerPolicy(ref -> ref.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .frameOptions(frame -> frame.sameOrigin())
        );

        if (oidcEnabled) {
            ClientRegistrationRepository repo = clientRegistrations.getIfAvailable();
            http.csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth
                            .requestMatchers("/actuator/health", "/actuator/info", "/css/**", "/js/**", "/vendor/**", "/oauth2/**", "/login/**").permitAll()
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
                    .logout(logout -> logout.logoutSuccessUrl("/"));
        } else {
            http.csrf(AbstractHttpConfigurer::disable)
                    .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        }

        return http.build();
    }
}
