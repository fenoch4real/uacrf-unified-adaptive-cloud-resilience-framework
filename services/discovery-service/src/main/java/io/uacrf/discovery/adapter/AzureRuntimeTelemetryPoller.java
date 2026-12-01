package io.uacrf.discovery.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.crypto.GcpOAuthAssertionSupport;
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
 * Polls live Azure Monitor metrics (Microsoft.Insights/metrics) and Azure Monitor Activity Logs
 * (Microsoft.Insights/eventtypes/management) via read-only Entra ID OAuth2 tokens (Reader + Monitoring Reader).
 */
@Component
public class AzureRuntimeTelemetryPoller {

    private final PiiPhiScrubber scrubber;
    private final AzureCredentialProvider credentialProvider;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final boolean enabled;
    private final String defaultSubscriptionId;
    private final String armBaseUrl;
    private RestClient restClient;

    @Autowired
    public AzureRuntimeTelemetryPoller(
            PiiPhiScrubber scrubber,
            AzureCredentialProvider credentialProvider,
            @Value("${uacrf.discovery.adapters.azure.enabled:false}") boolean enabled,
            @Value("${uacrf.discovery.adapters.azure.subscription-id:unconfigured}") String defaultSubscriptionId,
            @Value("${uacrf.discovery.adapters.azure.arm-base-url:https://management.azure.com}") String armBaseUrl) {
        this.scrubber = scrubber;
        this.credentialProvider = credentialProvider;
        this.enabled = enabled;
        this.defaultSubscriptionId = defaultSubscriptionId;
        this.armBaseUrl = stripTrailingSlash(isBlank(armBaseUrl) ? "https://management.azure.com" : armBaseUrl);
        this.restClient = RestClient.create();
    }

    public void setRestClientForTesting(RestClient customClient) {
        this.restClient = customClient;
    }

    public AzureRuntimeTelemetryPollResult poll(AzureRuntimeTelemetryPollRequest req) {
        if (!enabled) {
            throw new DiscoveryDomainException(HttpStatus.PRECONDITION_FAILED, "PROVIDER_ADAPTER_DISABLED",
                    "Azure discovery adapter is in standby (uacrf.discovery.adapters.azure.enabled=false).");
        }
        String subscriptionId = isBlank(req.subscriptionId()) ? defaultSubscriptionId : req.subscriptionId().trim();
        validateSafeHost(armBaseUrl);

        String token = credentialProvider.resolveAccessToken();
        if (isBlank(token)) {
            throw new DiscoveryDomainException(HttpStatus.PRECONDITION_FAILED, "MISSING_READ_ONLY_CREDENTIALS",
                    "Read-only Azure Entra OAuth2 credential is not configured for subscription [" + subscriptionId + "].");
        }

        int windowMinutes = req.windowMinutes() != null && req.windowMinutes() > 0 ? req.windowMinutes() : 60;
        boolean includeMetrics = req.includeMetrics() == null || req.includeMetrics();
        boolean includeLogs = req.includeLogs() == null || req.includeLogs();

        List<ObservationDto> observations = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        int metricsCount = 0;
        int logsCount = 0;

        if (includeMetrics) {
            try {
                List<ObservationDto> metricObs = fetchMonitorMetrics(
                        req.tenantId(), req.environmentId(), subscriptionId, req.resourceId(), token, windowMinutes);
                metricsCount = metricObs.size();
                observations.addAll(metricObs);
            } catch (org.springframework.web.client.HttpClientErrorException ex) {
                if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 403 || ex.getStatusCode().value() == 404) {
                    notes.add("Azure Monitor metrics skipped (" + ex.getStatusCode().value() + ")");
                } else {
                    throw ex;
                }
            }
        }

        if (includeLogs) {
            try {
                List<ObservationDto> logObs = fetchActivityLogs(
                        req.tenantId(), req.environmentId(), subscriptionId, token, windowMinutes);
                logsCount = logObs.size();
                observations.addAll(logObs);
            } catch (org.springframework.web.client.HttpClientErrorException ex) {
                if (ex.getStatusCode().value() == 400 || ex.getStatusCode().value() == 403 || ex.getStatusCode().value() == 404) {
                    notes.add("Azure Activity Logs skipped (" + ex.getStatusCode().value() + ")");
                } else {
                    throw ex;
                }
            }
        }

        String note = notes.isEmpty()
                ? "Collected live Azure Monitor metrics & Activity Log signals cleanly via Entra OAuth2."
                : String.join(" | ", notes);

        return new AzureRuntimeTelemetryPollResult(
                "AZURE", subscriptionId, "LIVE_ADAPTER", metricsCount, logsCount, observations, note
        );
    }

    private List<ObservationDto> fetchMonitorMetrics(
            UUID tenantId, UUID envId, String subscriptionId, String explicitResourceId,
            String token, int windowMinutes) {
        List<String> targets = !isBlank(explicitResourceId)
                ? List.of(normalizeArmResourcePath(explicitResourceId))
                : discoverSampleResourceIds(subscriptionId, token);
        if (targets.isEmpty()) {
            return List.of();
        }

        Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant start = end.minus(windowMinutes, ChronoUnit.MINUTES);
        String timespan = DateTimeFormatter.ISO_INSTANT.format(start) + "/" + DateTimeFormatter.ISO_INSTANT.format(end);

        List<ObservationDto> collected = new ArrayList<>();
        for (String armPath : targets) {
            if (collected.size() >= 10) {
                break;
            }
            try {
                List<String> metricNames = discoverMetricNames(armPath, token);
                if (metricNames.isEmpty()) {
                    continue;
                }
                String metricList = String.join(",", metricNames.subList(0, Math.min(3, metricNames.size())));
                URI uri = URI.create(armBaseUrl + armPath
                        + "/providers/Microsoft.Insights/metrics?api-version=2023-10-01"
                        + "&timespan=" + urlEnc(timespan)
                        + "&metricnames=" + urlEnc(metricList)
                        + "&aggregation=Average,Total");
                String raw = restClient.get().uri(uri)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .retrieve().body(String.class);
                collected.addAll(parseAzureMetrics(tenantId, envId, armPath, raw));
            } catch (org.springframework.web.client.HttpClientErrorException ignored) {
                // Skip individual ARM resource types that do not support metrics cleanly.
            }
        }
        return collected;
    }

    private List<String> discoverSampleResourceIds(String subscriptionId, String token) {
        if (isBlank(subscriptionId) || "unconfigured".equalsIgnoreCase(subscriptionId)) {
            return List.of();
        }
        try {
            String rgUrl = armBaseUrl + "/providers/Microsoft.ResourceGraph/resources?api-version=2022-10-01";
            Map<String, Object> body = Map.of(
                    "subscriptions", List.of(subscriptionId),
                    "query", "Resources | project id, type | limit 10",
                    "options", Map.of("resultFormat", "objectArray", "$top", 10)
            );
            String raw = restClient.post().uri(rgUrl)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve().body(String.class);
            JsonNode root = objectMapper.readTree(isBlank(raw) ? "{}" : raw);
            List<String> ids = new ArrayList<>();
            for (JsonNode item : root.path("data")) {
                String id = item.path("id").asText("");
                if (!id.isBlank()) {
                    ids.add(normalizeArmResourcePath(id));
                }
                if (ids.size() >= 5) {
                    break;
                }
            }
            return ids;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<String> discoverMetricNames(String armPath, String token) {
        try {
            String defUrl = armBaseUrl + armPath
                    + "/providers/Microsoft.Insights/metricDefinitions?api-version=2018-01-01";
            String raw = restClient.get().uri(defUrl)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve().body(String.class);
            JsonNode root = objectMapper.readTree(isBlank(raw) ? "{}" : raw);
            List<String> names = new ArrayList<>();
            for (JsonNode entry : root.path("value")) {
                String name = entry.path("name").path("value").asText("");
                if (!name.isBlank()) {
                    names.add(name);
                }
                if (names.size() >= 5) {
                    break;
                }
            }
            return names;
        } catch (Exception ex) {
            return List.of();
        }
    }

    public List<ObservationDto> parseAzureMetrics(UUID tenantId, UUID envId, String resourceId, String raw) {
        if (isBlank(raw)) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            List<ObservationDto> out = new ArrayList<>();
            Instant now = Instant.now();
            String safeRes = scrubber.scrubText(resourceId).sanitizedText();
            String subjectId = "urn:uacrf:azure:" + slug(safeRes);
            for (JsonNode metric : root.path("value")) {
                String metricName = scrubber.scrubText(metric.path("name").path("value").asText("azure-metric")).sanitizedText();
                String unit = metric.path("unit").asText("count").toLowerCase(Locale.ROOT);
                Double latestVal = null;
                Instant latestTs = now;
                for (JsonNode ts : metric.path("timeseries")) {
                    for (JsonNode dp : ts.path("data")) {
                        if (dp.hasNonNull("average")) {
                            latestVal = dp.path("average").asDouble();
                            latestTs = parseIso(dp.path("timeStamp").asText(""), now);
                        } else if (dp.hasNonNull("total")) {
                            latestVal = dp.path("total").asDouble();
                            latestTs = parseIso(dp.path("timeStamp").asText(""), now);
                        }
                    }
                }
                if (latestVal == null) {
                    continue;
                }
                String digest = CanonicalJson.digestObject(Map.of(
                        "provider", "AZURE", "resourceId", safeRes, "metric", metricName, "value", latestVal));
                out.add(new ObservationDto(
                        UUID.randomUUID(), tenantId, envId, null, subjectId, "AZURE", "METRIC_SAMPLE",
                        metricName, latestVal, unit, null, "INFO", "LIVE_ADAPTER", digest, safeRes, latestTs, now
                ));
            }
            return out;
        } catch (Exception ex) {
            throw new DiscoveryDomainException(HttpStatus.BAD_GATEWAY, "INVALID_AZURE_TELEMETRY_JSON",
                    "Failed to parse Azure Monitor metrics response: " + ex.getMessage());
        }
    }

    private List<ObservationDto> fetchActivityLogs(
            UUID tenantId, UUID envId, String subscriptionId, String token, int windowMinutes) {
        if (isBlank(subscriptionId) || "unconfigured".equalsIgnoreCase(subscriptionId)) {
            return List.of();
        }
        List<ObservationDto> windowed = queryActivityLogWindow(tenantId, envId, subscriptionId, token, windowMinutes);
        if (!windowed.isEmpty()) {
            return windowed;
        }
        if (windowMinutes < 14 * 24 * 60) {
            return queryActivityLogWindow(tenantId, envId, subscriptionId, token, 14 * 24 * 60);
        }
        return windowed;
    }

    private List<ObservationDto> queryActivityLogWindow(
            UUID tenantId, UUID envId, String subscriptionId, String token, int windowMinutes) {
        Instant end = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant start = end.minus(windowMinutes, ChronoUnit.MINUTES);
        String filter = "eventTimestamp ge '" + DateTimeFormatter.ISO_INSTANT.format(start)
                + "' and eventTimestamp le '" + DateTimeFormatter.ISO_INSTANT.format(end) + "'";
        URI uri = URI.create(armBaseUrl + "/subscriptions/" + urlEnc(subscriptionId)
                + "/providers/Microsoft.Insights/eventtypes/management/values?api-version=2015-04-01"
                + "&$filter=" + urlEnc(filter) + "&$top=25");
        String raw = restClient.get().uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .retrieve().body(String.class);
        return parseActivityLogs(tenantId, envId, subscriptionId, raw);
    }

    public List<ObservationDto> parseActivityLogs(UUID tenantId, UUID envId, String subscriptionId, String raw) {
        if (isBlank(raw)) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(raw);
            List<ObservationDto> out = new ArrayList<>();
            Instant now = Instant.now();
            for (JsonNode ev : root.path("value")) {
                String opName = ev.path("operationName").path("value").asText("azure.activity");
                String status = ev.path("status").path("value").asText("Succeeded");
                String level = ev.path("level").asText("Informational");
                String resourceId = ev.path("resourceId").asText("/subscriptions/" + subscriptionId);
                Instant occurred = parseIso(ev.path("eventTimestamp").asText(""), now);

                String safeOp = scrubber.scrubText(opName).sanitizedText();
                String safeRes = scrubber.scrubText(resourceId).sanitizedText();
                String severity = ("Critical".equalsIgnoreCase(level) || "Error".equalsIgnoreCase(level)
                        || "Failed".equalsIgnoreCase(status)) ? "ERROR"
                        : ("Warning".equalsIgnoreCase(level) ? "WARN" : "INFO");
                String pointer = "azure-activity://" + subscriptionId + "/" + safeOp;
                String subjectId = "urn:uacrf:azure:" + slug(safeRes);
                String digest = CanonicalJson.digestObject(Map.of(
                        "provider", "AZURE", "pointer", pointer, "ts", occurred.toString()));
                out.add(new ObservationDto(
                        UUID.randomUUID(), tenantId, envId, null, subjectId, "AZURE", "DEPLOYMENT_CHANGE",
                        pointer, 1.0, "event", null, severity, "LIVE_ADAPTER", digest,
                        safeOp + " [" + status + "]", occurred, now
                ));
                if (out.size() >= 25) {
                    break;
                }
            }
            return out;
        } catch (Exception ex) {
            throw new DiscoveryDomainException(HttpStatus.BAD_GATEWAY, "INVALID_AZURE_TELEMETRY_JSON",
                    "Failed to parse Azure Activity Logs response: " + ex.getMessage());
        }
    }

    public void validateSafeHost(String url) {
        if (GcpOAuthAssertionSupport.isUnsafeEgressHost(url)) {
            String host = url == null ? "" : URI.create(url).getHost();
            throw new DiscoveryDomainException(HttpStatus.FORBIDDEN, "SSRF_EGRESS_BLOCKED",
                    "Blocked unsafe Azure Monitor host [" + host + "] per SSRF egress policy.");
        }
    }

    private static String normalizeArmResourcePath(String resourceId) {
        String clean = resourceId.trim();
        return clean.startsWith("/") ? clean : "/" + clean;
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
        return clean.isBlank() ? "azure-resource" : (clean.length() > 64 ? clean.substring(0, 64) : clean);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
