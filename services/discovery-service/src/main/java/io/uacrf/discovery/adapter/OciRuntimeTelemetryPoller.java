package io.uacrf.discovery.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.crypto.GcpOAuthAssertionSupport;
import io.uacrf.crypto.OciRequestSignerSupport;
import io.uacrf.crypto.OciRequestSignerSupport.OciCredentials;
import io.uacrf.discovery.api.DiscoveryDomainException;
import io.uacrf.discovery.api.DiscoveryDtos.*;
import io.uacrf.discovery.service.PiiPhiScrubber;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Polls live Oracle Cloud Infrastructure (OCI) Monitoring metrics (telemetry.<region>.oci.oraclecloud.com)
 * and OCI Audit Events (audit.<region>.oci.oraclecloud.com) signed via native OCI Request Signature v1.
 */
@Component
public class OciRuntimeTelemetryPoller {

    private final PiiPhiScrubber scrubber;
    private final OciCredentialProvider credentialProvider;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final boolean enabled;
    private final String defaultRegion;
    private final String defaultCompartmentOcid;
    private final boolean telemetryUrlOverridden;
    private final boolean auditUrlOverridden;
    private final String telemetryBaseUrl;
    private final String auditBaseUrl;
    private RestClient restClient;

    @Autowired
    public OciRuntimeTelemetryPoller(
            PiiPhiScrubber scrubber,
            OciCredentialProvider credentialProvider,
            @Value("${uacrf.discovery.adapters.oci.enabled:false}") boolean enabled,
            @Value("${uacrf.discovery.adapters.oci.region:us-ashburn-1}") String defaultRegion,
            @Value("${uacrf.discovery.adapters.oci.tenancy-ocid:unconfigured}") String defaultTenancyOcid,
            @Value("${uacrf.discovery.adapters.oci.compartment-ocid:}") String compartmentOcid,
            @Value("${uacrf.discovery.adapters.oci.telemetry-url:}") String telemetryBaseUrl,
            @Value("${uacrf.discovery.adapters.oci.audit-url:}") String auditBaseUrl) {
        this.scrubber = scrubber;
        this.credentialProvider = credentialProvider;
        this.enabled = enabled;
        this.defaultRegion = defaultRegion;
        this.defaultCompartmentOcid = !isBlank(compartmentOcid) ? compartmentOcid.trim() : defaultTenancyOcid;
        this.telemetryUrlOverridden = !isBlank(telemetryBaseUrl);
        this.auditUrlOverridden = !isBlank(auditBaseUrl);
        this.telemetryBaseUrl = stripTrailingSlash(this.telemetryUrlOverridden
                ? telemetryBaseUrl : "https://telemetry." + defaultRegion + ".oci.oraclecloud.com");
        this.auditBaseUrl = stripTrailingSlash(this.auditUrlOverridden
                ? auditBaseUrl : "https://audit." + defaultRegion + ".oci.oraclecloud.com");
        this.restClient = RestClient.create();
    }

    public void setRestClientForTesting(RestClient customClient) {
        this.restClient = customClient;
    }

    public OciRuntimeTelemetryPollResult poll(OciRuntimeTelemetryPollRequest req) {
        if (!enabled) {
            throw new DiscoveryDomainException(HttpStatus.PRECONDITION_FAILED, "PROVIDER_ADAPTER_DISABLED",
                    "OCI discovery adapter is in standby (uacrf.discovery.adapters.oci.enabled=false).");
        }
        OciCredentials creds = credentialProvider.resolveCredentials(
                req.profile(), req.tenancyOcid(), req.region(), req.compartmentOcid());
        String bearer = credentialProvider.getExplicitBearerToken();
        if (!creds.isComplete() && isBlank(bearer)) {
            throw new DiscoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_READ_ONLY_CREDENTIALS",
                    "Read-only OCI Request Signature v1 or proxy credentials are not configured.");
        }
        String region = isBlank(req.region()) ? (!isBlank(creds.region()) ? creds.region() : defaultRegion) : req.region().trim();
        String effectiveTelemetryBase = telemetryUrlOverridden ? telemetryBaseUrl
                : "https://telemetry." + region + ".oci.oraclecloud.com";
        String effectiveAuditBase = auditUrlOverridden ? auditBaseUrl
                : "https://audit." + region + ".oci.oraclecloud.com";
        String compartment = !isBlank(req.compartmentOcid())
                ? req.compartmentOcid().trim()
                : (!isBlank(creds.effectiveCompartmentOcid()) ? creds.effectiveCompartmentOcid() : defaultCompartmentOcid);

        validateSafeHost(effectiveTelemetryBase);
        validateSafeHost(effectiveAuditBase);

        int windowMinutes = req.windowMinutes() != null && req.windowMinutes() > 0 ? req.windowMinutes() : 60;
        boolean includeMetrics = req.includeMetrics() == null || req.includeMetrics();
        boolean includeLogs = req.includeLogs() == null || req.includeLogs();

        List<ObservationDto> observations = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        int metricsCount = 0;
        int logsCount = 0;

        if (includeMetrics) {
            try {
                List<ObservationDto> metricObs = fetchOciMetrics(
                        req.tenantId(), req.environmentId(), region, compartment, effectiveTelemetryBase, creds, bearer, windowMinutes);
                metricsCount = metricObs.size();
                observations.addAll(metricObs);
            } catch (org.springframework.web.client.HttpClientErrorException ex) {
                if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 403 || ex.getStatusCode().value() == 404) {
                    notes.add("OCI Monitoring metrics skipped (" + ex.getStatusCode().value() + ")");
                } else {
                    throw ex;
                }
            }
        }

        if (includeLogs) {
            try {
                List<ObservationDto> auditObs = fetchOciAuditEvents(
                        req.tenantId(), req.environmentId(), region, compartment, effectiveAuditBase, creds, bearer, windowMinutes);
                logsCount = auditObs.size();
                observations.addAll(auditObs);
            } catch (org.springframework.web.client.HttpClientErrorException ex) {
                if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 403 || ex.getStatusCode().value() == 404) {
                    notes.add("OCI Audit events skipped (" + ex.getStatusCode().value() + ")");
                } else {
                    throw ex;
                }
            }
        }

        String note = notes.isEmpty()
                ? "Collected live OCI Monitoring metrics & Audit event signals cleanly via OCI Request Signature v1."
                : String.join(" | ", notes);

        return new OciRuntimeTelemetryPollResult(
                "OCI", region, compartment, "LIVE_ADAPTER", metricsCount, logsCount, observations, note
        );
    }

    private List<ObservationDto> fetchOciMetrics(
            UUID tenantId, UUID envId, String region, String compartmentId, String baseUrl,
            OciCredentials creds, String bearer, int windowMinutes) {
        if (isBlank(compartmentId) || "unconfigured".equalsIgnoreCase(compartmentId)) {
            return List.of();
        }
        List<MetricDef> defs = listActiveMetrics(compartmentId, baseUrl, creds, bearer);
        if (defs.isEmpty()) {
            defs = List.of(new MetricDef("oci_computeagent", "CpuUtilization"));
        }

        Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant start = end.minus(windowMinutes, ChronoUnit.MINUTES);
        String startIso = DateTimeFormatter.ISO_INSTANT.format(start);
        String endIso = DateTimeFormatter.ISO_INSTANT.format(end);

        List<ObservationDto> out = new ArrayList<>();
        URI uri = URI.create(baseUrl + "/20180401/metrics/actions/summarizeMetricsData?compartmentId="
                + urlEnc(compartmentId));
        for (MetricDef def : defs.stream().limit(5).toList()) {
            try {
                String query = def.metricName() + "[5m].mean()";
                String jsonBody = objectMapper.writeValueAsString(Map.of(
                        "namespace", def.namespace(),
                        "query", query,
                        "startTime", startIso,
                        "endTime", endIso
                ));
                byte[] bodyBytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                var spec = restClient.post().uri(uri).contentType(MediaType.APPLICATION_JSON);
                applyAuthHeaders(spec, "POST", uri, "application/json", bodyBytes, creds, bearer);
                String raw = spec.body(jsonBody).retrieve().body(String.class);
                out.addAll(parseOciMetrics(tenantId, envId, region, compartmentId, raw));
            } catch (org.springframework.web.client.HttpClientErrorException ignored) {
                // Skip individual metric namespaces without active streams.
            } catch (Exception ex) {
                throw new DiscoveryDomainException(HttpStatus.BAD_GATEWAY, "INVALID_OCI_TELEMETRY_JSON",
                        "Failed to query OCI Monitoring metrics: " + ex.getMessage());
            }
        }
        return out;
    }

    private List<MetricDef> listActiveMetrics(String compartmentId, String baseUrl, OciCredentials creds, String bearer) {
        try {
            URI uri = URI.create(baseUrl + "/20180401/metrics/actions/listMetrics?compartmentId="
                    + urlEnc(compartmentId) + "&limit=10");
            String jsonBody = "{}";
            byte[] bodyBytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            var spec = restClient.post().uri(uri).contentType(MediaType.APPLICATION_JSON);
            applyAuthHeaders(spec, "POST", uri, "application/json", bodyBytes, creds, bearer);
            String raw = spec.body(jsonBody).retrieve().body(String.class);
            if (isBlank(raw)) {
                return List.of();
            }
            JsonNode arr = objectMapper.readTree(raw);
            List<MetricDef> defs = new ArrayList<>();
            for (JsonNode entry : arr) {
                String ns = entry.path("namespace").asText("");
                String name = entry.path("name").asText("");
                if (!ns.isBlank() && !name.isBlank()) {
                    defs.add(new MetricDef(ns, name));
                }
            }
            return defs;
        } catch (Exception ex) {
            return List.of();
        }
    }

    public List<ObservationDto> parseOciMetrics(
            UUID tenantId, UUID envId, String region, String compartmentId, String raw) {
        if (isBlank(raw)) {
            return List.of();
        }
        try {
            JsonNode arr = objectMapper.readTree(raw);
            List<ObservationDto> out = new ArrayList<>();
            Instant now = Instant.now();
            for (JsonNode series : arr) {
                String ns = series.path("namespace").asText("oci");
                String name = series.path("name").asText("metric");
                String metricLabel = scrubber.scrubText(ns + " " + name).sanitizedText();
                JsonNode dps = series.path("aggregatedDatapoints");
                if (!dps.isArray() || dps.isEmpty()) {
                    continue;
                }
                JsonNode latest = dps.get(dps.size() - 1);
                double val = latest.path("value").asDouble(0.0);
                Instant occurred = parseIso(latest.path("timestamp").asText(""), now);
                String subjectId = "urn:uacrf:oci:" + region + ":" + slug(metricLabel);
                String digest = CanonicalJson.digestObject(Map.of(
                        "provider", "OCI", "region", region, "metric", metricLabel, "value", val));
                out.add(new ObservationDto(
                        UUID.randomUUID(), tenantId, envId, null, subjectId, "OCI", "METRIC_SAMPLE",
                        metricLabel, val, "count", null, "INFO", "LIVE_ADAPTER", digest,
                        scrubber.scrubText(compartmentId).sanitizedText(), occurred, now
                ));
            }
            return out;
        } catch (Exception ex) {
            throw new DiscoveryDomainException(HttpStatus.BAD_GATEWAY, "INVALID_OCI_TELEMETRY_JSON",
                    "Failed to parse OCI Monitoring metrics response: " + ex.getMessage());
        }
    }

    private List<ObservationDto> fetchOciAuditEvents(
            UUID tenantId, UUID envId, String region, String compartmentId, String baseUrl,
            OciCredentials creds, String bearer, int windowMinutes) {
        if (isBlank(compartmentId) || "unconfigured".equalsIgnoreCase(compartmentId)) {
            return List.of();
        }
        List<ObservationDto> windowed = queryAuditWindow(tenantId, envId, region, compartmentId, baseUrl, creds, bearer, windowMinutes);
        if (!windowed.isEmpty()) {
            return windowed;
        }
        if (windowMinutes < 14 * 24 * 60) {
            return queryAuditWindow(tenantId, envId, region, compartmentId, baseUrl, creds, bearer, 14 * 24 * 60);
        }
        return windowed;
    }

    private List<ObservationDto> queryAuditWindow(
            UUID tenantId, UUID envId, String region, String compartmentId, String baseUrl,
            OciCredentials creds, String bearer, int windowMinutes) {
        Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant start = end.minus(windowMinutes, ChronoUnit.MINUTES);
        URI uri = URI.create(baseUrl + "/20190901/auditEvents?compartmentId=" + urlEnc(compartmentId)
                + "&startTime=" + urlEnc(DateTimeFormatter.ISO_INSTANT.format(start))
                + "&endTime=" + urlEnc(DateTimeFormatter.ISO_INSTANT.format(end)));
        var spec = restClient.get().uri(uri);
        applyAuthHeaders(spec, "GET", uri, null, null, creds, bearer);
        String raw = spec.retrieve().body(String.class);
        return parseOciAuditEvents(tenantId, envId, region, raw);
    }

    public List<ObservationDto> parseOciAuditEvents(UUID tenantId, UUID envId, String region, String raw) {
        if (isBlank(raw)) {
            return List.of();
        }
        try {
            JsonNode arr = objectMapper.readTree(raw);
            List<ObservationDto> out = new ArrayList<>();
            Instant now = Instant.now();
            for (JsonNode ev : arr) {
                String eventType = ev.path("eventType").asText("oci.audit.event");
                JsonNode data = ev.path("data");
                String resName = data.path("resourceName").asText(data.path("resourceId").asText("oci-resource"));
                int statusCode = data.path("response").path("status").asInt(200);
                Instant occurred = parseIso(ev.path("eventTime").asText(""), now);

                String safeEventType = scrubber.scrubText(eventType).sanitizedText();
                String safeRes = scrubber.scrubText(resName).sanitizedText();
                String severity = statusCode >= 500 ? "ERROR" : (statusCode >= 400 ? "WARN" : "INFO");
                String pointer = "oci-audit://" + region + "/" + safeEventType;
                String subjectId = "urn:uacrf:oci:" + region + ":" + slug(safeRes);
                String digest = CanonicalJson.digestObject(Map.of(
                        "provider", "OCI", "pointer", pointer, "ts", occurred.toString()));
                out.add(new ObservationDto(
                        UUID.randomUUID(), tenantId, envId, null, subjectId, "OCI", "DEPLOYMENT_CHANGE",
                        pointer, 1.0, "event", null, severity, "LIVE_ADAPTER", digest,
                        safeRes + " [HTTP " + statusCode + "]", occurred, now
                ));
                if (out.size() >= 25) {
                    break;
                }
            }
            return out;
        } catch (Exception ex) {
            throw new DiscoveryDomainException(HttpStatus.BAD_GATEWAY, "INVALID_OCI_TELEMETRY_JSON",
                    "Failed to parse OCI Audit events response: " + ex.getMessage());
        }
    }

    private void applyAuthHeaders(
            RestClient.RequestHeadersSpec<?> spec,
            String method, URI uri, String contentType, byte[] bodyBytes,
            OciCredentials creds, String bearer) {
        if (creds != null && creds.isComplete()) {
            OciRequestSignerSupport.signRequest(method, uri, contentType, bodyBytes, creds, Instant.now())
                    .forEach(spec::header);
        } else {
            spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        }
    }

    public void validateSafeHost(String url) {
        if (GcpOAuthAssertionSupport.isUnsafeEgressHost(url)) {
            String host = url == null ? "" : URI.create(url).getHost();
            throw new DiscoveryDomainException(HttpStatus.FORBIDDEN, "SSRF_EGRESS_BLOCKED",
                    "Blocked unsafe OCI telemetry host [" + host + "] per SSRF egress policy.");
        }
    }

    private static Instant parseIso(String text, Instant fallback) {
        if (isBlank(text)) {
            return fallback;
        }
        try {
            return Instant.parse(text);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private static String urlEnc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static String stripTrailingSlash(String url) {
        return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String slug(String value) {
        String clean = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return clean.isBlank() ? "oci-resource" : (clean.length() > 64 ? clean.substring(0, 64) : clean);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private record MetricDef(String namespace, String metricName) {
    }
}
