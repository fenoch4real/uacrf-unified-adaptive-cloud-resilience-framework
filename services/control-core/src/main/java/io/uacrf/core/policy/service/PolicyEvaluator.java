package io.uacrf.core.policy.service;

import io.uacrf.crypto.CanonicalJson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * OPA Rego Policy Evaluator implementing the 4 canonical outcomes from policies/baseline.rego:
 * DENY, RECOMMEND, APPROVAL_REQUIRED, PREAUTHORIZED.
 * Supports strict fail-closed production enforcement when OPA is unreachable or malformed.
 */
@Component
public class PolicyEvaluator {

    private static final Logger log = LoggerFactory.getLogger(PolicyEvaluator.class);
    private static final Set<String> VALID_OUTCOMES = Set.of(
            "DENY", "RECOMMEND", "APPROVAL_REQUIRED", "PREAUTHORIZED"
    );

    private final boolean opaEnabled;
    private final boolean strictFailClosed;
    private final String opaUrl;
    private final int maxBlastRadius;
    private final String defaultBundleVersion;
    private final RestClient restClient;

    public PolicyEvaluator(boolean opaEnabled, String opaUrl, int maxBlastRadius) {
        this(opaEnabled, false, opaUrl, maxBlastRadius, 2000, "baseline-1.0.0");
    }

    @Autowired
    public PolicyEvaluator(
            @Value("${uacrf.policy.opa.enabled:false}") boolean opaEnabled,
            @Value("${uacrf.policy.opa.strict-fail-closed:false}") boolean strictFailClosed,
            @Value("${uacrf.policy.opa.url:http://localhost:8181/v1/data/uacrf/authz/decision}") String opaUrl,
            @Value("${uacrf.policy.max-blast-radius:3}") int maxBlastRadius,
            @Value("${uacrf.policy.opa.timeout-ms:2000}") int timeoutMs,
            @Value("${uacrf.policy.bundle-version:baseline-1.0.0}") String defaultBundleVersion) {
        this.opaEnabled = opaEnabled;
        this.strictFailClosed = strictFailClosed;
        this.opaUrl = opaUrl;
        this.maxBlastRadius = maxBlastRadius;
        this.defaultBundleVersion = defaultBundleVersion == null || defaultBundleVersion.isBlank()
                ? "baseline-1.0.0" : defaultBundleVersion;

        int boundedTimeoutMs = Math.max(250, timeoutMs);
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(boundedTimeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(boundedTimeoutMs));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public PolicyVerdict evaluate(String environmentKind, String evidenceQualification,
                                  boolean reversible, int blastRadius, boolean runbookCertified) {
        return evaluate(new PolicyEvaluationRequest(
                null,
                environmentKind,
                evidenceQualification,
                "COMPLETE",
                reversible,
                blastRadius,
                runbookCertified,
                null,
                false
        ));
    }

    @SuppressWarnings("unchecked")
    public PolicyVerdict evaluate(PolicyEvaluationRequest req) {
        Map<String, Object> inputPayload = buildOpaInput(req);
        String inputDigest = CanonicalJson.digestObject(inputPayload);

        if (opaEnabled) {
            try {
                Map<String, Object> resp = restClient.post().uri(opaUrl)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("input", inputPayload))
                        .retrieve()
                        .body(new ParameterizedTypeReference<>() {});
                if (resp != null && resp.get("result") instanceof Map<?, ?> result) {
                    Object outcomeObj = result.get("outcome");
                    String outcome = outcomeObj == null ? "" : String.valueOf(outcomeObj);
                    if (VALID_OUTCOMES.contains(outcome)) {
                        List<String> reasons = (List<String>) result.get("reasons");
                        Object versionObj = result.get("policyVersion");
                        String version = versionObj == null || String.valueOf(versionObj).isBlank()
                                ? defaultBundleVersion : String.valueOf(versionObj);
                        return new PolicyVerdict(
                                outcome,
                                reasons != null ? reasons : List.of("OPA_EVALUATED"),
                                "OPA_HTTP",
                                version,
                                inputDigest
                        );
                    }
                }
                log.warn("OPA returned null or unrecognized outcome from {}; strictFailClosed={}", opaUrl, strictFailClosed);
                if (strictFailClosed) {
                    return new PolicyVerdict(
                            "DENY",
                            List.of("OPA_MALFORMED_RESPONSE_FAIL_CLOSED"),
                            "OPA_FAIL_CLOSED",
                            defaultBundleVersion,
                            inputDigest
                    );
                }
            } catch (Exception ex) {
                log.warn("OPA request to {} failed ({}); strictFailClosed={}", opaUrl, ex.getMessage(), strictFailClosed);
                if (strictFailClosed) {
                    return new PolicyVerdict(
                            "DENY",
                            List.of("OPA_UNAVAILABLE_FAIL_CLOSED"),
                            "OPA_FAIL_CLOSED",
                            defaultBundleVersion,
                            inputDigest
                    );
                }
            }
        }

        return evaluateEmbeddedBaseline(req, inputDigest);
    }

    public OpaStatus status() {
        boolean reachable = false;
        if (opaEnabled) {
            try {
                var response = restClient.get().uri(resolveHealthUrl()).retrieve().toBodilessEntity();
                reachable = response.getStatusCode().is2xxSuccessful();
            } catch (Exception ex) {
                log.debug("OPA health check failed: {}", ex.getMessage());
            }
        }
        return new OpaStatus(
                opaEnabled,
                strictFailClosed,
                opaUrl,
                reachable,
                defaultBundleVersion,
                maxBlastRadius
        );
    }

    private PolicyVerdict evaluateEmbeddedBaseline(PolicyEvaluationRequest req, String inputDigest) {
        int effectiveMax = effectiveMaxBlastRadius(req.sectorMaxBlastRadius());
        if (!req.reversible() || req.blastRadius() > effectiveMax) {
            return new PolicyVerdict("DENY", List.of("BLAST_RADIUS_OR_IRREVERSIBILITY_EXCEEDED"),
                    "JAVA_BASELINE", defaultBundleVersion, inputDigest);
        }
        if (!"QUALIFIED".equalsIgnoreCase(req.evidenceQualification())) {
            return new PolicyVerdict("RECOMMEND", List.of("EVIDENCE_PROVISIONAL_OR_UNKNOWN"),
                    "JAVA_BASELINE", defaultBundleVersion, inputDigest);
        }
        if ("production".equalsIgnoreCase(req.environmentKind())
                || !req.runbookCertified()
                || !"COMPLETE".equalsIgnoreCase(req.graphReconciliationStatus())
                || req.requireDistinctApproval()) {
            return new PolicyVerdict("APPROVAL_REQUIRED", List.of("PRODUCTION_OR_CRITICAL_REQUIRES_DISTINCT_APPROVAL"),
                    "JAVA_BASELINE", defaultBundleVersion, inputDigest);
        }
        return new PolicyVerdict("PREAUTHORIZED", List.of("NONPROD_REVERSIBLE_CERTIFIED_PATTERN"),
                "JAVA_BASELINE", defaultBundleVersion, inputDigest);
    }

    private Map<String, Object> buildOpaInput(PolicyEvaluationRequest req) {
        Map<String, Object> policyBlock = new LinkedHashMap<>();
        policyBlock.put("maxBlastRadius", maxBlastRadius);
        if (req.sectorMaxBlastRadius() != null && req.sectorMaxBlastRadius() > 0) {
            policyBlock.put("sectorMaxBlastRadius", req.sectorMaxBlastRadius());
        }
        policyBlock.put("requireDistinctApproval", req.requireDistinctApproval());

        Map<String, Object> input = new LinkedHashMap<>();
        if (req.tenantId() != null) {
            input.put("tenantId", req.tenantId().toString());
        }
        input.put("environment", req.environmentKind());
        input.put("evidenceQualification", req.evidenceQualification());
        input.put("graphReconciliationStatus", req.graphReconciliationStatus());
        input.put("runbook", Map.of("certified", req.runbookCertified()));
        input.put("policy", policyBlock);
        input.put("action", Map.of("reversible", req.reversible(), "blastRadius", req.blastRadius()));
        return input;
    }

    private int effectiveMaxBlastRadius(Integer sectorMaxBlastRadius) {
        if (sectorMaxBlastRadius != null && sectorMaxBlastRadius > 0) {
            return Math.min(maxBlastRadius, sectorMaxBlastRadius);
        }
        return maxBlastRadius;
    }

    private String resolveHealthUrl() {
        int idx = opaUrl.indexOf("/v1/");
        String base = idx > 0 ? opaUrl.substring(0, idx) : opaUrl;
        return base + "/health?bundles=true";
    }

    public record PolicyEvaluationRequest(
            UUID tenantId,
            String environmentKind,
            String evidenceQualification,
            String graphReconciliationStatus,
            boolean reversible,
            int blastRadius,
            boolean runbookCertified,
            Integer sectorMaxBlastRadius,
            boolean requireDistinctApproval
    ) {
    }

    public record PolicyVerdict(
            String outcome,
            List<String> reasons,
            String evaluationEngine,
            String policyVersion,
            String inputDigest
    ) {
    }

    public record OpaStatus(
            boolean opaEnabled,
            boolean strictFailClosed,
            String opaUrl,
            boolean opaReachable,
            String bundleVersion,
            int maxBlastRadius
    ) {
    }
}
