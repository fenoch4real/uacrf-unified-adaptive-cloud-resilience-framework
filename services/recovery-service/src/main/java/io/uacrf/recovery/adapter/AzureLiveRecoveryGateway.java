package io.uacrf.recovery.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.crypto.GcpOAuthAssertionSupport;
import io.uacrf.recovery.api.RecoveryDomainException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Toggle-gated Azure Live Recovery Execution Gateway (S11 / NFR-SEC-003).
 * Uses ONLY dedicated S11 execution credentials (UACRF_RECOVERY_AZURE_*), strictly separated from S03 discovery,
 * exchanges Entra OAuth2 tokens, and enforces P3 target/traffic bounds.
 */
@Component
public class AzureLiveRecoveryGateway {

    private static final String ARM_SCOPE = "https://management.azure.com/.default";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final boolean enabled;
    private final String subscriptionId;
    private final String resourceGroup;
    private final String tenantId;
    private final String clientId;
    private final String clientSecret;
    private final String credentialsFile;
    private final String explicitToken;
    private final String oauthBaseUrl;
    private final String armBaseUrl;
    private final AtomicReference<CachedToken> tokenCache = new AtomicReference<>();
    private RestClient restClient;

    @Autowired
    public AzureLiveRecoveryGateway(
            @Value("${uacrf.recovery.adapters.azure.enabled:false}") boolean enabled,
            @Value("${uacrf.recovery.adapters.azure.subscription-id:unconfigured}") String subscriptionId,
            @Value("${uacrf.recovery.adapters.azure.resource-group:uacrf-sandbox-rg}") String resourceGroup,
            @Value("${uacrf.recovery.adapters.azure.tenant-id:}") String tenantId,
            @Value("${uacrf.recovery.adapters.azure.client-id:}") String clientId,
            @Value("${uacrf.recovery.adapters.azure.client-secret:}") String clientSecret,
            @Value("${uacrf.recovery.adapters.azure.credentials-file:}") String credentialsFile,
            @Value("${uacrf.recovery.adapters.azure.bearer-token:}") String explicitToken,
            @Value("${uacrf.recovery.adapters.azure.oauth-token-url:https://login.microsoftonline.com}") String oauthBaseUrl,
            @Value("${uacrf.recovery.adapters.azure.arm-base-url:https://management.azure.com}") String armBaseUrl) {
        this.enabled = enabled;
        this.subscriptionId = subscriptionId;
        this.resourceGroup = resourceGroup;
        this.tenantId = tenantId;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.credentialsFile = credentialsFile;
        this.explicitToken = explicitToken;
        this.oauthBaseUrl = stripTrailingSlash(isBlank(oauthBaseUrl)
                ? "https://login.microsoftonline.com" : oauthBaseUrl);
        this.armBaseUrl = stripTrailingSlash(isBlank(armBaseUrl)
                ? "https://management.azure.com" : armBaseUrl);
        this.restClient = RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()).build();
    }

    public void setRestClientForTesting(RestClient customClient) {
        this.restClient = customClient;
        this.tokenCache.set(null);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String executeAzureMutation(BoundedRecoveryAuthorization auth, String targetCanonicalId, String targetVersion) {
        return dispatchAzureMutation(auth, targetCanonicalId, targetVersion, false);
    }

    public String compensateAzureMutation(BoundedRecoveryAuthorization auth, String targetCanonicalId, String previousVersion) {
        return dispatchAzureMutation(auth, targetCanonicalId, previousVersion, true);
    }

    private String dispatchAzureMutation(
            BoundedRecoveryAuthorization auth, String targetCanonicalId, String desiredVersion, boolean compensating) {
        if (!enabled) {
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "AZURE_LIVE_ADAPTER_DISABLED",
                    "Azure live execution adapter is disabled (uacrf.recovery.adapters.azure.enabled=false).");
        }
        String token = resolveSeparateExecutionToken();
        String slug = extractResourceSlug(targetCanonicalId);
        String tag = compensating ? "[LIVE_AZURE_COMPENSATED]" : "[LIVE_AZURE_MUTATION]";

        if ("AZURE_VMSS_REIMAGE".equals(auth.actionType()) || "CLOUD_CAPACITY_SCALE".equals(auth.actionType())) {
            String baseVmssUrl = armBaseUrl + "/subscriptions/" + subscriptionId + "/resourceGroups/" + resourceGroup
                    + "/providers/Microsoft.Compute/virtualMachineScaleSets/" + slug;
            Integer numericCapacity = parseOptionalInt(desiredVersion);
            if ("CLOUD_CAPACITY_SCALE".equals(auth.actionType()) || numericCapacity != null) {
                int requestedSize = numericCapacity != null ? numericCapacity : Math.max(1, auth.maximumTargets());
                int boundedSize = Math.min(Math.max(1, auth.maximumTargets()), Math.max(1, requestedSize));
                String url = baseVmssUrl + "?api-version=2024-03-01";
                validateSafeEndpoint(url);
                restClient.patch().uri(url)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("sku", Map.of("capacity", boundedSize)))
                        .retrieve().toBodilessEntity();
                return tag + " Scaled Azure VMSS [" + slug + "] in rg [" + resourceGroup
                        + "] capacity=" + boundedSize + " (maxTargetsCap=" + auth.maximumTargets() + ").";
            }
            String url = baseVmssUrl + "/reimage?api-version=2024-03-01";
            validateSafeEndpoint(url);
            restClient.post().uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("instanceIds", java.util.List.of(desiredVersion)))
                    .retrieve().toBodilessEntity();
            return tag + " Reimaged Azure VMSS [" + slug + "] instance/version=" + desiredVersion
                    + " (authId=" + auth.authorizationId() + ").";
        }

        if ("AZURE_TRAFFIC_DRAIN".equals(auth.actionType()) || "TRAFFIC_SHIFT_ROLLBACK".equals(auth.actionType())) {
            int boundedPercent = Math.min(100, Math.max(1, auth.maximumTrafficPercentage()));
            String url = armBaseUrl + "/subscriptions/" + subscriptionId + "/resourceGroups/" + resourceGroup
                    + "/providers/Microsoft.Network/trafficManagerProfiles/" + slug
                    + "/azureEndpoints/primary?api-version=2022-04-01";
            validateSafeEndpoint(url);
            restClient.patch().uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("properties", Map.of(
                            "endpointStatus", "Enabled",
                            "weight", boundedPercent,
                            "customHeaders", java.util.List.of(Map.of("name", "x-uacrf-target-version", "value", desiredVersion))
                    )))
                    .retrieve().toBodilessEntity();
            return tag + " Updated Azure Traffic Manager profile [" + slug + "] in rg [" + resourceGroup
                    + "] to version=" + desiredVersion + " (weightCap=" + boundedPercent + "%, authId=" + auth.authorizationId() + ").";
        }

        throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "UNSUPPORTED_LIVE_AZURE_ACTION",
                "Action [" + auth.actionType() + "] is not supported for live Azure mutation.");
    }

    /**
     * Enforces NFR-SEC-003 by reading ONLY S11-dedicated Azure execution credentials (never S03 discovery credentials).
     */
    private String resolveSeparateExecutionToken() {
        if (!isBlank(explicitToken)) {
            return explicitToken.trim();
        }
        CachedToken cached = tokenCache.get();
        if (cached != null && cached.expiresAt().isAfter(Instant.now().plusSeconds(30))) {
            return cached.accessToken();
        }
        String tid = tenantId;
        String cid = clientId;
        String sec = clientSecret;
        if ((isBlank(tid) || isBlank(cid) || isBlank(sec)) && !isBlank(credentialsFile)) {
            Path path = Path.of(credentialsFile.trim());
            if (Files.isRegularFile(path)) {
                try {
                    JsonNode node = objectMapper.readTree(Files.readString(path));
                    tid = firstNonBlank(tid, node.path("tenantId").asText(""), node.path("tenant").asText(""));
                    cid = firstNonBlank(cid, node.path("clientId").asText(""), node.path("appId").asText(""));
                    sec = firstNonBlank(sec, node.path("clientSecret").asText(""), node.path("password").asText(""));
                } catch (Exception ex) {
                    throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_EXECUTION_CREDENTIALS",
                            "Failed to parse S11 Azure execution credentials file: " + ex.getMessage());
                }
            }
        }
        if (isBlank(tid) || isBlank(cid) || isBlank(sec)) {
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_EXECUTION_CREDENTIALS",
                    "NFR-SEC-003: Separate Azure execution credentials (UACRF_RECOVERY_AZURE_TOKEN or UACRF_RECOVERY_AZURE_TENANT_ID/CLIENT_ID/SECRET/CREDENTIALS_FILE) are required.");
        }
        String tokenEndpoint = oauthBaseUrl.endsWith("/oauth2/v2.0/token")
                ? oauthBaseUrl
                : oauthBaseUrl + "/" + tid.trim() + "/oauth2/v2.0/token";
        validateSafeEndpoint(tokenEndpoint);

        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", cid.trim());
            form.add("client_secret", sec.trim());
            form.add("scope", ARM_SCOPE);

            String raw = restClient.post().uri(tokenEndpoint)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            JsonNode json = objectMapper.readTree(raw == null ? "{}" : raw);
            String token = json.path("access_token").asText("");
            if (token.isBlank()) {
                throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_EXECUTION_CREDENTIALS",
                        "Entra ID token exchange for S11 execution returned empty access_token.");
            }
            long expiresIn = Math.max(60L, json.path("expires_in").asLong(3599L));
            tokenCache.set(new CachedToken(token, Instant.now().plusSeconds(expiresIn)));
            return token;
        } catch (RecoveryDomainException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_EXECUTION_CREDENTIALS",
                    "Failed to resolve S11 Azure execution token: " + ex.getMessage());
        }
    }

    public void validateSafeEndpoint(String url) {
        if (GcpOAuthAssertionSupport.isUnsafeEgressHost(url)) {
            String host = url == null ? "" : URI.create(url).getHost();
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "SSRF_EGRESS_BLOCKED",
                    "Blocked unsafe Azure recovery target host [" + host + "] per SSRF egress policy.");
        }
    }

    private static String extractResourceSlug(String targetCanonicalId) {
        if (isBlank(targetCanonicalId)) {
            return "default";
        }
        int colonIdx = targetCanonicalId.lastIndexOf(':');
        int slashIdx = targetCanonicalId.lastIndexOf('/');
        int idx = Math.max(colonIdx, slashIdx);
        String slug = idx >= 0 && idx + 1 < targetCanonicalId.length() ? targetCanonicalId.substring(idx + 1) : targetCanonicalId;
        return slug.isBlank() ? "default" : slug;
    }

    private static Integer parseOptionalInt(String value) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception ex) {
            return null;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (!isBlank(v)) {
                return v;
            }
        }
        return "";
    }

    private static String stripTrailingSlash(String url) {
        return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private record CachedToken(String accessToken, Instant expiresAt) {
    }
}
