package io.uacrf.discovery.adapter;

import io.uacrf.crypto.OciRequestSignerSupport;
import io.uacrf.crypto.OciRequestSignerSupport.OciCredentials;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Resolves read-only Oracle Cloud Infrastructure (OCI) credentials for S03 discovery & telemetry polling.
 * Never reuses or touches S11 recovery credentials (NFR-SEC-003).
 */
@Component
public class OciCredentialProvider {

    private final String tenancyOcid;
    private final String userOcid;
    private final String fingerprint;
    private final String keyFile;
    private final String privateKeyPem;
    private final String configFile;
    private final String profile;
    private final String region;
    private final String compartmentOcid;
    private final String explicitBearerToken;

    @Autowired
    public OciCredentialProvider(
            @Value("${uacrf.discovery.adapters.oci.tenancy-ocid:}") String tenancyOcid,
            @Value("${uacrf.discovery.adapters.oci.user-ocid:}") String userOcid,
            @Value("${uacrf.discovery.adapters.oci.fingerprint:}") String fingerprint,
            @Value("${uacrf.discovery.adapters.oci.key-file:}") String keyFile,
            @Value("${uacrf.discovery.adapters.oci.private-key:}") String privateKeyPem,
            @Value("${uacrf.discovery.adapters.oci.config-file:}") String configFile,
            @Value("${uacrf.discovery.adapters.oci.profile:DEFAULT}") String profile,
            @Value("${uacrf.discovery.adapters.oci.region:us-ashburn-1}") String region,
            @Value("${uacrf.discovery.adapters.oci.compartment-ocid:}") String compartmentOcid,
            @Value("${uacrf.discovery.adapters.oci.bearer-token:}") String explicitBearerToken) {
        this.tenancyOcid = tenancyOcid;
        this.userOcid = userOcid;
        this.fingerprint = fingerprint;
        this.keyFile = keyFile;
        this.privateKeyPem = privateKeyPem;
        this.configFile = configFile;
        this.profile = profile;
        this.region = region;
        this.compartmentOcid = compartmentOcid;
        this.explicitBearerToken = explicitBearerToken == null ? "" : explicitBearerToken.trim();
    }

    public OciCredentials resolveCredentials() {
        return resolveCredentials(null, null, null, null);
    }

    public OciCredentials resolveCredentials(
            String profileOverride, String tenancyOverride, String regionOverride, String compartmentOverride) {
        String effectiveProfile = !isBlank(profileOverride) ? profileOverride.trim() : profile;
        String effectiveTenancy = !isBlank(tenancyOverride) ? cleanUnconfigured(tenancyOverride) : cleanUnconfigured(tenancyOcid);
        String effectiveRegion = !isBlank(regionOverride) ? regionOverride.trim() : region;
        String effectiveCompartment = !isBlank(compartmentOverride) ? cleanUnconfigured(compartmentOverride) : cleanUnconfigured(compartmentOcid);
        return OciRequestSignerSupport.resolveCredentials(
                effectiveTenancy, userOcid, fingerprint, keyFile, privateKeyPem,
                configFile, effectiveProfile, effectiveRegion, effectiveCompartment,
                System.getenv(), System.getProperty("user.home", ""));
    }

    private static boolean isBlank(String v) {
        return v == null || v.isBlank();
    }

    public String getExplicitBearerToken() {
        return explicitBearerToken;
    }

    private static String cleanUnconfigured(String v) {
        if (v == null || "unconfigured".equalsIgnoreCase(v.trim())) {
            return "";
        }
        return v.trim();
    }
}
