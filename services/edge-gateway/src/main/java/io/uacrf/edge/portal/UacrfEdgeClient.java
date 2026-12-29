package io.uacrf.edge.portal;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.edge.EdgeProxyController;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Portal BFF client dispatching in-process through EdgeProxyController when running inside EDGE01,
 * or over HTTP RestClient when constructed explicitly for external stub testing.
 */
@Component
public class UacrfEdgeClient {

    private final EdgeProxyController edgeProxy;
    private final RestClient client;
    private final OAuth2AuthorizedClientService authorizedClientService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public UacrfEdgeClient(
            EdgeProxyController edgeProxy,
            ObjectProvider<OAuth2AuthorizedClientService> authorizedClientServiceProvider) {
        this.edgeProxy = edgeProxy;
        this.client = null;
        this.authorizedClientService = authorizedClientServiceProvider != null
                ? authorizedClientServiceProvider.getIfAvailable()
                : null;
    }

    public UacrfEdgeClient(String edgeBaseUrl) {
        this(edgeBaseUrl, null);
    }

    public UacrfEdgeClient(
            String edgeBaseUrl,
            ObjectProvider<OAuth2AuthorizedClientService> authorizedClientServiceProvider) {
        this.edgeProxy = null;
        this.authorizedClientService = authorizedClientServiceProvider != null
                ? authorizedClientServiceProvider.getIfAvailable()
                : null;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(2000);
        factory.setReadTimeout(12000);
        this.client = RestClient.builder().baseUrl(edgeBaseUrl).requestFactory(factory).build();
    }

    public <T> List<T> getList(String path, Class<T> elementType) {
        try {
            if (edgeProxy != null) {
                ResponseEntity<byte[]> resp = edgeProxy.forwardInProcess(
                        HttpMethod.GET, path, null, null, null, resolveBearerToken(), null);
                if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) {
                    return List.of();
                }
                List<Map<String, Object>> raw = objectMapper.readValue(resp.getBody(), new TypeReference<>() {});
                if (raw == null) return List.of();
                @SuppressWarnings("unchecked")
                List<T> cast = (List<T>) raw;
                return cast;
            }
            var spec = client.get().uri(path);
            applyAuthHeaders(spec, null, null);
            List<Map<String, Object>> raw = spec.retrieve().body(new ParameterizedTypeReference<>() {});
            if (raw == null) return List.of();
            @SuppressWarnings("unchecked")
            List<T> cast = (List<T>) raw;
            return cast;
        } catch (Exception ex) {
            return Collections.emptyList();
        }
    }

    public Map<String, Object> getObject(String path) {
        if (edgeProxy != null) {
            ResponseEntity<byte[]> resp = edgeProxy.forwardInProcess(
                    HttpMethod.GET, path, null, null, null, resolveBearerToken(), null);
            return decodeMapOrThrow(resp);
        }
        var spec = client.get().uri(path);
        applyAuthHeaders(spec, null, null);
        return spec.retrieve().body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> getObjectOrEmpty(String path) {
        try {
            Map<String, Object> obj = getObject(path);
            return obj != null ? obj : Collections.emptyMap();
        } catch (Exception ex) {
            return Collections.emptyMap();
        }
    }

    public Map<String, Object> postJson(String path, UUID actorId, String idempotencyKey, Object payload) {
        if (edgeProxy != null) {
            byte[] jsonBytes = encodeJson(payload);
            ResponseEntity<byte[]> resp = edgeProxy.forwardInProcess(
                    HttpMethod.POST, path, null, actorId, idempotencyKey, resolveBearerToken(), jsonBytes);
            return decodeMapOrThrow(resp);
        }
        var spec = client.post().uri(path).contentType(MediaType.APPLICATION_JSON);
        applyAuthHeaders(spec, actorId, null);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            spec.header("Idempotency-Key", idempotencyKey);
        }
        return spec.body(payload).retrieve().body(new ParameterizedTypeReference<>() {});
    }

    public Map<String, Object> putJson(String path, UUID actorId, Object payload) {
        if (edgeProxy != null) {
            byte[] jsonBytes = encodeJson(payload);
            ResponseEntity<byte[]> resp = edgeProxy.forwardInProcess(
                    HttpMethod.PUT, path, null, actorId, null, resolveBearerToken(), jsonBytes);
            return decodeMapOrThrow(resp);
        }
        var spec = client.put().uri(path).contentType(MediaType.APPLICATION_JSON);
        applyAuthHeaders(spec, actorId, null);
        return spec.body(payload).retrieve().body(new ParameterizedTypeReference<>() {});
    }

    public ResponseEntity<byte[]> forwardRaw(
            HttpMethod method,
            String pathAndQuery,
            UUID tenantId,
            UUID actorId,
            String idempotencyKey,
            byte[] body) {
        if (edgeProxy != null) {
            byte[] payload = body;
            if ((payload == null || payload.length == 0)
                    && (method == HttpMethod.POST || method == HttpMethod.PUT || method == HttpMethod.PATCH)) {
                payload = "{}".getBytes(StandardCharsets.UTF_8);
            }
            return edgeProxy.forwardInProcess(
                    method, pathAndQuery, tenantId, actorId, idempotencyKey, resolveBearerToken(), payload);
        }
        try {
            var spec = client.method(method).uri(pathAndQuery);
            applyAuthHeaders(spec, actorId, tenantId);
            if (idempotencyKey != null && !idempotencyKey.isBlank()) {
                spec.header("Idempotency-Key", idempotencyKey);
            }
            if (body != null && body.length > 0) {
                spec.contentType(MediaType.APPLICATION_JSON).body(body);
            } else if (method == HttpMethod.POST || method == HttpMethod.PUT || method == HttpMethod.PATCH) {
                spec.contentType(MediaType.APPLICATION_JSON).body("{}");
            }
            ResponseEntity<byte[]> upstream = spec.retrieve().toEntity(byte[].class);
            MediaType ct = upstream.getHeaders().getContentType() != null
                    ? upstream.getHeaders().getContentType()
                    : MediaType.APPLICATION_JSON;
            return ResponseEntity.status(upstream.getStatusCode()).contentType(ct).body(upstream.getBody());
        } catch (RestClientResponseException ex) {
            MediaType ct = ex.getResponseHeaders() != null && ex.getResponseHeaders().getContentType() != null
                    ? ex.getResponseHeaders().getContentType()
                    : MediaType.APPLICATION_JSON;
            return ResponseEntity.status(ex.getStatusCode()).contentType(ct).body(ex.getResponseBodyAsByteArray());
        } catch (ResourceAccessException ex) {
            byte[] err = "{\"code\":\"EDGE_UNAVAILABLE\",\"message\":\"EDGE01 API Gateway unreachable\"}".getBytes(StandardCharsets.UTF_8);
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).contentType(MediaType.APPLICATION_JSON).body(err);
        }
    }

    private byte[] encodeJson(Object payload) {
        try {
            return objectMapper.writeValueAsBytes(payload != null ? payload : Map.of());
        } catch (Exception ex) {
            return "{}".getBytes(StandardCharsets.UTF_8);
        }
    }

    private Map<String, Object> decodeMapOrThrow(ResponseEntity<byte[]> resp) {
        byte[] bytes = resp.getBody() != null ? resp.getBody() : new byte[0];
        if (!resp.getStatusCode().is2xxSuccessful()) {
            if (resp.getStatusCode().is4xxClientError()) {
                throw HttpClientErrorException.create(
                        resp.getStatusCode(), resp.getStatusCode().toString(), resp.getHeaders(), bytes, StandardCharsets.UTF_8);
            }
            throw HttpServerErrorException.create(
                    resp.getStatusCode(), resp.getStatusCode().toString(), resp.getHeaders(), bytes, StandardCharsets.UTF_8);
        }
        if (bytes.length == 0) {
            return Collections.emptyMap();
        }
        try {
            return objectMapper.readValue(bytes, new TypeReference<>() {});
        } catch (Exception ex) {
            return Collections.emptyMap();
        }
    }

    private void applyAuthHeaders(RestClient.RequestHeadersSpec<?> spec, UUID actorId, UUID tenantId) {
        if (actorId != null) {
            spec.header("X-UACRF-Actor-Id", actorId.toString());
        }
        if (tenantId != null) {
            spec.header("X-UACRF-Tenant-Id", tenantId.toString());
        }
        String bearer = resolveBearerToken();
        if (bearer != null && !bearer.isBlank()) {
            spec.header("Authorization", "Bearer " + bearer);
        }
    }

    private String resolveBearerToken() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof OAuth2AuthenticationToken oauthToken) {
            if (authorizedClientService != null) {
                OAuth2AuthorizedClient authorized = authorizedClientService.loadAuthorizedClient(
                        oauthToken.getAuthorizedClientRegistrationId(),
                        oauthToken.getName()
                );
                if (authorized != null && authorized.getAccessToken() != null) {
                    return authorized.getAccessToken().getTokenValue();
                }
            }
            if (oauthToken.getPrincipal() instanceof OidcUser oidcUser && oidcUser.getIdToken() != null) {
                return oidcUser.getIdToken().getTokenValue();
            }
        }
        return null;
    }
}
