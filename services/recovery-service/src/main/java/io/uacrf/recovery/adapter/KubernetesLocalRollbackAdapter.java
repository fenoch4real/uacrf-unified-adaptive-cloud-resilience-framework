package io.uacrf.recovery.adapter;

import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.recovery.api.RecoveryDomainException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * Toggle-gated Kubernetes Workload Rollback Adapter (P3 / S11).
 * Runs safely in DRY_RUN_SIMULATED mode unless both the tenant live-execution toggle
 * and {@code uacrf.recovery.adapters.kubernetes.enabled=true} are explicitly enabled.
 */
@Component
public class KubernetesLocalRollbackAdapter implements ProviderActionAdapter {

    private static final Set<String> SUPPORTED = Set.of("K8S_ROLLBACK_DEPLOYMENT", "TRAFFIC_SHIFT_ROLLBACK");

    private final boolean enabled;
    private final String apiServerUrl;
    private final String namespace;
    private final String bearerToken;
    private final String tokenFile;
    private RestClient restClient;

    public KubernetesLocalRollbackAdapter() {
        this(false, "https://kubernetes.default.svc", "default", "", "");
    }

    @Autowired
    public KubernetesLocalRollbackAdapter(
            @Value("${uacrf.recovery.adapters.kubernetes.enabled:false}") boolean enabled,
            @Value("${uacrf.recovery.adapters.kubernetes.api-server-url:https://kubernetes.default.svc}") String apiServerUrl,
            @Value("${uacrf.recovery.adapters.kubernetes.namespace:default}") String namespace,
            @Value("${uacrf.recovery.adapters.kubernetes.bearer-token:}") String bearerToken,
            @Value("${uacrf.recovery.adapters.kubernetes.token-file:/var/run/secrets/kubernetes.io/serviceaccount/token}") String tokenFile) {
        this.enabled = enabled;
        this.apiServerUrl = stripTrailingSlash(apiServerUrl);
        this.namespace = namespace == null || namespace.isBlank() ? "default" : namespace.trim();
        this.bearerToken = bearerToken == null ? "" : bearerToken.trim();
        this.tokenFile = tokenFile == null ? "" : tokenFile.trim();
        this.restClient = RestClient.create();
    }

    public void setRestClientForTesting(RestClient customClient) {
        this.restClient = customClient;
    }

    @Override
    public String adapterKey() {
        return "k8s-rollback-adapter";
    }

    @Override
    public boolean supportsAction(String actionType) {
        return SUPPORTED.contains(actionType);
    }

    @Override
    public AdapterOutcome execute(BoundedRecoveryAuthorization auth, String targetCanonicalId, String targetVersion) {
        return new AdapterOutcome(
                true,
                "Rolled back workload [" + targetCanonicalId + "] to bounded revision [" + targetVersion
                        + "] under authId=" + auth.authorizationId() + " within single-deployment cap=" + auth.maximumTargets()
        );
    }

    @Override
    public AdapterOutcome compensate(BoundedRecoveryAuthorization auth, String targetCanonicalId, String previousVersion) {
        return new AdapterOutcome(
                true,
                "Bounded compensation restored prior snapshot for [" + targetCanonicalId
                        + "] after mandatory P6 validation probe failed."
        );
    }

    @Override
    public AdapterOutcome execute(
            BoundedRecoveryAuthorization auth, String targetCanonicalId, String targetVersion, boolean liveExecution) {
        if (!liveExecution) {
            return ProviderActionAdapter.super.execute(auth, targetCanonicalId, targetVersion, false);
        }
        return dispatchLivePatch(auth, targetCanonicalId, targetVersion, false);
    }

    @Override
    public AdapterOutcome compensate(
            BoundedRecoveryAuthorization auth, String targetCanonicalId, String previousVersion, boolean liveExecution) {
        if (!liveExecution) {
            return ProviderActionAdapter.super.compensate(auth, targetCanonicalId, previousVersion, false);
        }
        return dispatchLivePatch(auth, targetCanonicalId, previousVersion, true);
    }

    private AdapterOutcome dispatchLivePatch(
            BoundedRecoveryAuthorization auth, String targetCanonicalId, String desiredVersion, boolean compensating) {
        if (!enabled) {
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "K8S_LIVE_ADAPTER_DISABLED",
                    "Kubernetes live rollback adapter is disabled (uacrf.recovery.adapters.kubernetes.enabled=false).");
        }
        if (auth.maximumTargets() < 1 || auth.targetCanonicalIds() == null || !auth.targetCanonicalIds().contains(targetCanonicalId)) {
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "P3_TARGET_OUT_OF_BOUNDS",
                    "Requested target [" + targetCanonicalId + "] exceeds P3 bounded recovery authorization targets.");
        }
        String deploymentName = extractDeploymentSlug(targetCanonicalId);
        String targetUrl = apiServerUrl + "/apis/apps/v1/namespaces/" + namespace + "/deployments/" + deploymentName;
        validateSafeEndpoint(targetUrl);

        String token = resolveToken();
        if (token.isBlank()) {
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_K8S_CREDENTIALS",
                    "Kubernetes ServiceAccount token or bearer-token is not configured for S11 live rollback.");
        }

        Map<String, Object> patchPayload = Map.of(
                "spec", Map.of(
                        "template", Map.of(
                                "metadata", Map.of(
                                        "annotations", Map.of(
                                                "uacrf.io/authorization-id", auth.authorizationId(),
                                                "uacrf.io/nonce", auth.nonce(),
                                                "uacrf.io/target-version", desiredVersion,
                                                "uacrf.io/compensated", String.valueOf(compensating),
                                                "kubectl.kubernetes.io/restartedAt", Instant.now().toString()
                                        )
                                )
                        )
                )
        );

        restClient.patch()
                .uri(URI.create(targetUrl))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.valueOf("application/strategic-merge-patch+json"))
                .body(patchPayload)
                .retrieve()
                .toBodilessEntity();

        String verb = compensating ? "Compensated" : "Patched live";
        return new AdapterOutcome(
                true,
                verb + " Kubernetes Deployment [" + namespace + "/" + deploymentName + "] -> version ["
                        + desiredVersion + "] via " + apiServerUrl + " (authId=" + auth.authorizationId() + ")"
        );
    }

    private String resolveToken() {
        if (!bearerToken.isBlank()) {
            return bearerToken;
        }
        if (!tokenFile.isBlank()) {
            Path p = Path.of(tokenFile);
            if (Files.isRegularFile(p)) {
                try {
                    return Files.readString(p, StandardCharsets.UTF_8).trim();
                } catch (Exception ignored) {
                    return "";
                }
            }
        }
        return "";
    }

    private static void validateSafeEndpoint(String url) {
        URI uri = URI.create(url);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        if (!"https".equals(scheme) && !"http".equals(scheme)) {
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "INVALID_ENDPOINT_SCHEME",
                    "Unsupported Kubernetes API scheme [" + scheme + "]");
        }
        if (host.equals("169.254.169.254") || host.equals("metadata.google.internal") || host.startsWith("169.254.")) {
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "SSRF_EGRESS_BLOCKED",
                    "Blocked unsafe Kubernetes target host [" + host + "] per SSRF egress policy.");
        }
    }

    private static String extractDeploymentSlug(String canonicalId) {
        if (canonicalId == null || canonicalId.isBlank()) {
            return "workload";
        }
        int idx = canonicalId.lastIndexOf(':');
        String tail = idx >= 0 && idx + 1 < canonicalId.length() ? canonicalId.substring(idx + 1) : canonicalId;
        String clean = tail.toLowerCase().replaceAll("[^a-z0-9-]+", "-").replaceAll("^-+|-+$", "");
        return clean.isBlank() ? "workload" : clean;
    }

    private static String stripTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return "https://kubernetes.default.svc";
        }
        String trimmed = url.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
