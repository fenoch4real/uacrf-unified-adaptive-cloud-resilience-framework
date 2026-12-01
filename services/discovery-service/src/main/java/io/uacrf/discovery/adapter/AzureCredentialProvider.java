package io.uacrf.discovery.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.crypto.GcpOAuthAssertionSupport;
import io.uacrf.discovery.api.DiscoveryDomainException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Resolves read-only Microsoft Entra ID (Azure AD) OAuth2 access tokens for Azure Resource Graph
 * and Azure Monitor polling. Supports:
 * 1. Explicit short-lived bearer token (UACRF_DISCOVERY_AZURE_TOKEN)
 * 2. Cached Service Principal OAuth2 client_credentials exchange (Entra v2.0)
 * 3. External JSON credentials file (~/.config/azure/uacrf-azure-sandbox.json) or standard AZURE_* env vars
 */
@Component
public class AzureCredentialProvider {

    private static final String ARM_SCOPE = "https://management.azure.com/.default";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String tenantId;
    private final String clientId;
    private final String clientSecret;
    private final String explicitToken;
    private final String credentialsFile;
    private final String oauthBaseUrl;
    private final ConcurrentHashMap<String, CachedToken> tokenCache = new ConcurrentHashMap<>();
    private RestClient restClient;

    public AzureCredentialProvider(
            String tenantId,
            String clientId,
            String clientSecret,
            String explicitToken,
            String oauthBaseUrl) {
        this(tenantId, clientId, clientSecret, "", explicitToken, oauthBaseUrl);
    }

    @Autowired
    public AzureCredentialProvider(
            @Value("${uacrf.discovery.adapters.azure.tenant-id:}") String tenantId,
            @Value("${uacrf.discovery.adapters.azure.client-id:}") String clientId,
            @Value("${uacrf.discovery.adapters.azure.client-secret:}") String clientSecret,
            @Value("${uacrf.discovery.adapters.azure.credentials-file:}") String credentialsFile,
            @Value("${uacrf.discovery.adapters.azure.bearer-token:}") String explicitToken,
            @Value("${uacrf.discovery.adapters.azure.oauth-token-url:https://login.microsoftonline.com}") String oauthBaseUrl) {
        this.tenantId = tenantId;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.credentialsFile = credentialsFile;
        this.explicitToken = explicitToken;
        this.oauthBaseUrl = stripTrailingSlash(isBlank(oauthBaseUrl)
                ? "https://login.microsoftonline.com" : oauthBaseUrl);
        this.restClient = RestClient.create();
    }

    public void setRestClientForTesting(RestClient customClient) {
        this.restClient = customClient;
        this.tokenCache.clear();
    }

    public String resolveAccessToken() {
        return resolveAccessToken(System.getenv(), System.getProperty("user.home", ""), null);
    }

    public String resolveAccessToken(String credentialsFileOverride) {
        return resolveAccessToken(System.getenv(), System.getProperty("user.home", ""), credentialsFileOverride);
    }

    public String resolveAccessToken(Map<String, String> env, String userHome) {
        return resolveAccessToken(env, userHome, null);
    }

    public String resolveAccessToken(Map<String, String> env, String userHome, String credentialsFileOverride) {
        if (!isBlank(explicitToken)) {
            return explicitToken.trim();
        }
        ServicePrincipalCreds sp = resolveServicePrincipal(env, userHome, credentialsFileOverride);
        if (sp == null || !sp.isComplete()) {
            return "";
        }
        String cacheKey = sp.tenantId() + "|" + sp.clientId();
        CachedToken cached = tokenCache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(Instant.now().plusSeconds(30))) {
            return cached.accessToken();
        }

        String tokenEndpoint = oauthBaseUrl.endsWith("/oauth2/v2.0/token")
                ? oauthBaseUrl
                : oauthBaseUrl + "/" + sp.tenantId() + "/oauth2/v2.0/token";
        validateSafeTokenEndpoint(tokenEndpoint);

        try {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", sp.clientId());
            form.add("client_secret", sp.clientSecret());
            form.add("scope", ARM_SCOPE);

            String raw = restClient.post().uri(tokenEndpoint)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class);
            JsonNode json = objectMapper.readTree(raw == null ? "{}" : raw);
            String token = json.path("access_token").asText("");
            if (token.isBlank()) {
                throw new DiscoveryDomainException(HttpStatus.PRECONDITION_FAILED, "INVALID_AZURE_CREDENTIALS",
                        "Entra ID token exchange did not return an access_token.");
            }
            long expiresIn = Math.max(60L, json.path("expires_in").asLong(3599L));
            tokenCache.put(cacheKey, new CachedToken(token, Instant.now().plusSeconds(expiresIn)));
            return token;
        } catch (DiscoveryDomainException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new DiscoveryDomainException(HttpStatus.PRECONDITION_FAILED, "INVALID_AZURE_CREDENTIALS",
                    "Failed to resolve Entra ID OAuth2 token: " + ex.getMessage());
        }
    }

    private ServicePrincipalCreds resolveServicePrincipal(Map<String, String> env, String userHome, String credentialsFileOverride) {
        boolean hasOverrideFile = !isBlank(credentialsFileOverride);
        String tid = hasOverrideFile ? null : firstNonBlank(tenantId, env != null ? env.get("AZURE_TENANT_ID") : null);
        String cid = hasOverrideFile ? null : firstNonBlank(clientId, env != null ? env.get("AZURE_CLIENT_ID") : null);
        String sec = hasOverrideFile ? null : firstNonBlank(clientSecret, env != null ? env.get("AZURE_CLIENT_SECRET") : null);
        if (!isBlank(tid) && !isBlank(cid) && !isBlank(sec)) {
            return new ServicePrincipalCreds(tid.trim(), cid.trim(), sec.trim());
        }
        Path path = hasOverrideFile ? Path.of(credentialsFileOverride.trim()) : resolveCredentialsPath(userHome);
        if (path != null && Files.isRegularFile(path)) {
            try {
                JsonNode node = objectMapper.readTree(Files.readString(path));
                tid = firstNonBlank(tid, node.path("tenantId").asText(""), node.path("tenant").asText(""));
                cid = firstNonBlank(cid, node.path("clientId").asText(""), node.path("appId").asText(""));
                sec = firstNonBlank(sec, node.path("clientSecret").asText(""), node.path("password").asText(""));
                if (!isBlank(tid) && !isBlank(cid) && !isBlank(sec)) {
                    return new ServicePrincipalCreds(tid.trim(), cid.trim(), sec.trim());
                }
            } catch (Exception ex) {
                throw new DiscoveryDomainException(HttpStatus.PRECONDITION_FAILED, "INVALID_AZURE_CREDENTIALS",
                        "Failed to read Azure credentials file [" + path.getFileName() + "]: " + ex.getMessage());
            }
        }
        return null;
    }

    private Path resolveCredentialsPath(String userHome) {
        if (!isBlank(credentialsFile)) {
            return Path.of(credentialsFile.trim());
        }
        if (!isBlank(userHome)) {
            Path standard = Path.of(userHome, ".config", "azure", "uacrf-azure-sandbox.json");
            if (Files.isRegularFile(standard)) {
                return standard;
            }
        }
        return null;
    }

    public void validateSafeTokenEndpoint(String url) {
        if (GcpOAuthAssertionSupport.isUnsafeEgressHost(url)) {
            String host = url == null ? "" : URI.create(url).getHost();
            throw new DiscoveryDomainException(HttpStatus.FORBIDDEN, "SSRF_EGRESS_BLOCKED",
                    "Blocked unsafe Azure Entra endpoint host [" + host + "] per SSRF egress policy.");
        }
    }

    private static String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return "";
        }
        for (String c : candidates) {
            if (!isBlank(c)) {
                return c;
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

    private record ServicePrincipalCreds(String tenantId, String clientId, String clientSecret) {
        boolean isComplete() {
            return !isBlank(tenantId) && !isBlank(clientId) && !isBlank(clientSecret);
        }
    }

    private record CachedToken(String accessToken, Instant expiresAt) {
    }
}
