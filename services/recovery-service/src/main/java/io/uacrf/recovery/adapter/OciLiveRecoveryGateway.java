package io.uacrf.recovery.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.contracts.authority.BoundedRecoveryAuthorization;
import io.uacrf.crypto.GcpOAuthAssertionSupport;
import io.uacrf.crypto.OciRequestSignerSupport;
import io.uacrf.crypto.OciRequestSignerSupport.OciCredentials;
import io.uacrf.recovery.api.RecoveryDomainException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Toggle-gated OCI Live Recovery Execution Gateway (S11 / NFR-SEC-003).
 * Uses ONLY dedicated S11 execution credentials (UACRF_RECOVERY_OCI_*), strictly separated from S03 discovery,
 * signs live requests via OCI Request Signature v1 (rsa-sha256), and enforces P3 target/traffic bounds.
 */
@Component
public class OciLiveRecoveryGateway {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final boolean enabled;
    private final String region;
    private final String tenancyOcid;
    private final String userOcid;
    private final String fingerprint;
    private final String keyFile;
    private final String privateKeyPem;
    private final String configFile;
    private final String profile;
    private final String loadBalancerOcid;
    private final String iaasBaseUrl;
    private RestClient restClient;

    @Autowired
    public OciLiveRecoveryGateway(
            @Value("${uacrf.recovery.adapters.oci.enabled:false}") boolean enabled,
            @Value("${uacrf.recovery.adapters.oci.region:us-ashburn-1}") String region,
            @Value("${uacrf.recovery.adapters.oci.tenancy-ocid:}") String tenancyOcid,
            @Value("${uacrf.recovery.adapters.oci.user-ocid:}") String userOcid,
            @Value("${uacrf.recovery.adapters.oci.fingerprint:}") String fingerprint,
            @Value("${uacrf.recovery.adapters.oci.key-file:}") String keyFile,
            @Value("${uacrf.recovery.adapters.oci.private-key:}") String privateKeyPem,
            @Value("${uacrf.recovery.adapters.oci.config-file:}") String configFile,
            @Value("${uacrf.recovery.adapters.oci.profile:uacrf-exec}") String profile,
            @Value("${uacrf.recovery.adapters.oci.load-balancer-ocid:unconfigured}") String loadBalancerOcid,
            @Value("${uacrf.recovery.adapters.oci.iaas-base-url:}") String iaasBaseUrl) {
        this.enabled = enabled;
        this.region = region;
        this.tenancyOcid = tenancyOcid;
        this.userOcid = userOcid;
        this.fingerprint = fingerprint;
        this.keyFile = keyFile;
        this.privateKeyPem = privateKeyPem;
        this.configFile = configFile;
        this.profile = profile;
        this.loadBalancerOcid = loadBalancerOcid;
        this.iaasBaseUrl = stripTrailingSlash(isBlank(iaasBaseUrl)
                ? "https://iaas." + region + ".oci.oraclecloud.com" : iaasBaseUrl);
        this.restClient = RestClient.create();
    }

    public void setRestClientForTesting(RestClient customClient) {
        this.restClient = customClient;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String executeOciMutation(BoundedRecoveryAuthorization auth, String targetCanonicalId, String targetVersion) {
        return dispatchOciMutation(auth, targetCanonicalId, targetVersion, false);
    }

    public String compensateOciMutation(BoundedRecoveryAuthorization auth, String targetCanonicalId, String previousVersion) {
        return dispatchOciMutation(auth, targetCanonicalId, previousVersion, true);
    }

    private String dispatchOciMutation(
            BoundedRecoveryAuthorization auth, String targetCanonicalId, String desiredVersion, boolean compensating) {
        if (!enabled) {
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "OCI_LIVE_ADAPTER_DISABLED",
                    "OCI live execution adapter is disabled (uacrf.recovery.adapters.oci.enabled=false).");
        }
        OciCredentials creds = resolveSeparateExecutionCredentials();
        String slug = extractResourceSlug(targetCanonicalId);
        String tag = compensating ? "[LIVE_OCI_COMPENSATED]" : "[LIVE_OCI_MUTATION]";

        if ("OCI_INSTANCE_POOL_SCALE".equals(auth.actionType()) || "CLOUD_CAPACITY_SCALE".equals(auth.actionType())) {
            int requestedSize = parseIntOrDefault(desiredVersion, Math.max(1, auth.maximumTargets()));
            int boundedSize = Math.min(Math.max(1, auth.maximumTargets()), Math.max(1, requestedSize));
            URI uri = URI.create(iaasBaseUrl + "/20160918/instancePools/" + slug);
            validateSafeEndpoint(uri.toString());
            String jsonBody = writeJson(Map.of("size", boundedSize));
            sendSignedPut(uri, jsonBody, creds);
            return tag + " Updated OCI Instance Pool [" + slug + "] in " + region
                    + " size=" + boundedSize + " (maxTargetsCap=" + auth.maximumTargets() + ").";
        }

        if ("OCI_BACKEND_DRAIN".equals(auth.actionType()) || "TRAFFIC_SHIFT_ROLLBACK".equals(auth.actionType())) {
            int boundedWeight = Math.min(100, Math.max(1, auth.maximumTrafficPercentage()));
            URI uri = URI.create(iaasBaseUrl + "/20170115/loadBalancers/" + loadBalancerOcid + "/backendSets/" + slug);
            validateSafeEndpoint(uri.toString());
            String jsonBody = writeJson(Map.of(
                    "backends", List.of(Map.of(
                            "name", desiredVersion,
                            "weight", boundedWeight,
                            "drain", !compensating
                    ))
            ));
            sendSignedPut(uri, jsonBody, creds);
            return tag + " Updated OCI Load Balancer [" + loadBalancerOcid + "] backendSet [" + slug
                    + "] version=" + desiredVersion + " drain=" + !compensating + " (weightCap=" + boundedWeight + "%).";
        }

        throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "UNSUPPORTED_LIVE_OCI_ACTION",
                "Action [" + auth.actionType() + "] is not supported for live OCI mutation.");
    }

    private void sendSignedPut(URI uri, String jsonBody, OciCredentials creds) {
        byte[] bodyBytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        var spec = restClient.put().uri(uri).contentType(MediaType.APPLICATION_JSON);
        OciRequestSignerSupport.signRequest("PUT", uri, "application/json", bodyBytes, creds, Instant.now())
                .forEach(spec::header);
        spec.body(jsonBody).retrieve().toBodilessEntity();
    }

    /**
     * Enforces NFR-SEC-003 by reading ONLY S11-dedicated OCI credentials (never env OCI_* or S03 [DEFAULT] profile).
     */
    private OciCredentials resolveSeparateExecutionCredentials() {
        OciCredentials creds = (!isBlank(tenancyOcid) && !isBlank(userOcid) && !isBlank(fingerprint)
                && (!isBlank(keyFile) || !isBlank(privateKeyPem)))
                ? OciRequestSignerSupport.resolveCredentials(
                        tenancyOcid, userOcid, fingerprint, keyFile, privateKeyPem, "", "", region, "", Map.of(), "")
                : (!isBlank(configFile)
                        ? OciRequestSignerSupport.resolveCredentials(
                                "", "", "", "", "", configFile, profile, region, "", Map.of(), "")
                        : new OciCredentials("", "", "", "", region, ""));
        if (!creds.isComplete()) {
            throw new RecoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_EXECUTION_CREDENTIALS",
                    "NFR-SEC-003: Separate OCI execution credentials (UACRF_RECOVERY_OCI_TENANCY/USER_OCID/FINGERPRINT/KEY_FILE or UACRF_RECOVERY_OCI_CONFIG_FILE) are required.");
        }
        return creds;
    }

    public void validateSafeEndpoint(String url) {
        if (GcpOAuthAssertionSupport.isUnsafeEgressHost(url)) {
            String host = url == null ? "" : URI.create(url).getHost();
            throw new RecoveryDomainException(HttpStatus.FORBIDDEN, "SSRF_EGRESS_BLOCKED",
                    "Blocked unsafe OCI recovery target host [" + host + "] per SSRF egress policy.");
        }
    }

    private String writeJson(Map<String, Object> body) {
        try {
            return objectMapper.writeValueAsString(body);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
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

    private static int parseIntOrDefault(String value, int fallback) {
        try {
            return Integer.parseInt(value.trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String stripTrailingSlash(String url) {
        return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
