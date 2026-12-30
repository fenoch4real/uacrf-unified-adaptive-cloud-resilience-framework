package io.uacrf.edge.portal;

import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

@Component
public class PortalContextService {

    public static final UUID DEFAULT_ACTOR_ID = UUID.fromString("33333333-3333-7333-8333-333333333303");
    private static final String PROD_BOUNDARY_ENV_ID = "22222222-2222-7222-8222-222222222223";
    private static final String SANDBOX_LAB_ENV_ID = "22222222-2222-7222-8222-222222222222";
    private static final Pattern EPHEMERAL_TEST_ENV_PATTERN =
            Pattern.compile("^(JourneyE2E|ReviewE2E|Sample Sandbox|Live Cloud)\\s+\\d{10,}$");

    static boolean isEphemeralTestEnvironment(Map<?, ?> env) {
        if (env == null) return false;
        Object rawName = env.get("name");
        String name = rawName != null ? String.valueOf(rawName).trim() : "";
        return EPHEMERAL_TEST_ENV_PATTERN.matcher(name).matches();
    }

    private final UacrfEdgeClient edge;
    private final UUID defaultTenantId;
    private final UUID defaultEnvId;
    private final boolean oidcEnabled;
    private final boolean sandboxFlushEnabled;

    @Autowired
    public PortalContextService(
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

    public record ResolvedContext(
            UUID tenantId,
            UUID environmentId,
            UUID actorId,
            String actorName,
            boolean oidcAuthenticated,
            boolean oidcEnabled,
            List<String> oidcRoles,
            boolean sandboxFlushEnabled,
            List<Map> environments,
            Map activeEnvironment,
            List<Map> actors
    ) {}

    public ResolvedContext resolve(HttpSession session) {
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
            // Allow authenticated operators to switch environments within their OIDC-bound tenant;
            // token environment_id serves only as the initial default when no session selection exists.
            envId = envId != null
                    ? envId
                    : firstUuidClaim(attrs, "environment_id", "environment", defaultEnvId);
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
        Map activeEnv = Map.of("name", "Production", "envClass", "PRODUCTION", "production", true, "environmentId", envId.toString());
        if (!environments.isEmpty()) {
            final UUID activeEnvId = envId;
            activeEnv = environments.stream()
                    .filter(e -> activeEnvId.toString().equals(String.valueOf(e.get("environmentId"))))
                    .findFirst()
                    .orElse(environments.getFirst());
            Object resolvedId = activeEnv.get("environmentId");
            if (resolvedId != null) {
                envId = UUID.fromString(String.valueOf(resolvedId));
            }
        }

        var actors = edge.getList("/v1/principals?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
        if (!oidcAuthenticated && actorId == null) {
            var eligibleOwners = edge.getList("/v1/owner-candidates?tenantId=" + tenantId + "&environmentId=" + envId, Map.class);
            var pool = !eligibleOwners.isEmpty() ? eligibleOwners : actors;
            if (!pool.isEmpty()) {
                final UUID targetEnvId = envId;
                var preferred = pool.stream()
                        .filter(a -> "Maya Chen".equals(a.get("displayName"))
                                || targetEnvId.toString().equals(String.valueOf(a.get("environmentId"))))
                        .findFirst()
                        .orElse(pool.getFirst());
                actorId = UUID.fromString(String.valueOf(preferred.get("principalId")));
                actorName = String.valueOf(preferred.get("displayName"));
            } else {
                actorId = DEFAULT_ACTOR_ID;
                actorName = "Maya Chen (Sandbox Owner)";
            }
        }

        final String activeEnvIdStr = envId.toString();
        var visibleEnvironments = environments.stream()
                .filter(e -> activeEnvIdStr.equals(String.valueOf(e.get("environmentId"))) || !isEphemeralTestEnvironment(e))
                .sorted(Comparator
                        .comparing((Map e) -> {
                            String id = String.valueOf(e.get("environmentId"));
                            if (PROD_BOUNDARY_ENV_ID.equals(id)) return 0;
                            if (SANDBOX_LAB_ENV_ID.equals(id)) return 1;
                            return 2;
                        })
                        .thenComparing(e -> e.get("name") != null ? String.valueOf(e.get("name")) : "", String.CASE_INSENSITIVE_ORDER))
                .toList();

        return new ResolvedContext(
                tenantId, envId, actorId, actorName != null ? actorName : "Operator",
                oidcAuthenticated, oidcEnabled, oidcRoles, sandboxFlushEnabled,
                visibleEnvironments, activeEnv, actors
        );
    }

    public boolean isOidcEnabled() {
        return oidcEnabled;
    }

    public boolean isSandboxFlushEnabled() {
        return sandboxFlushEnabled;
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
                // Fall through to subject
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
}
