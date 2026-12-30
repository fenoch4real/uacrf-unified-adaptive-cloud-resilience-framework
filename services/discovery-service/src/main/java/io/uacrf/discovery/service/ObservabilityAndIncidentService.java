package io.uacrf.discovery.service;

import tools.jackson.databind.JsonNode;
import io.uacrf.discovery.api.DiscoveryDtos.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.*;

/**
 * Day-1 Observability & Incident Ingestion Adapters for S03 Discovery:
 * - Prometheus PromQL / SLI metric importer (supports push payloads & live PromQL queries)
 * - Datadog series / SLO importer
 * - PagerDuty v3 webhook ingestion
 * - Traversal AI-SRE triage webhook ingestion (tagged as AI_HYPOTHESIS_UNVERIFIED; never triggers autonomous recovery)
 */
@Service
public class ObservabilityAndIncidentService {

    private static final int DEFAULT_MAX_FRESHNESS_SECONDS = 300;
    private static final double AVAILABILITY_SLO_THRESHOLD = 99.9;
    private static final double ERROR_RATE_THRESHOLD_PCT = 1.0;
    private static final double LATENCY_P99_THRESHOLD_MS = 250.0;

    private final DiscoveryIngestionService ingestionService;
    private final RestClient prometheusClient;
    private final RestClient objectivesClient;
    private final String defaultPrometheusUrl;
    private final boolean evaluateObjectivesOnIngest;

    public ObservabilityAndIncidentService(
            DiscoveryIngestionService ingestionService,
            @Value("${uacrf.discovery.adapters.prometheus.base-url:}") String defaultPrometheusUrl,
            @Value("${uacrf.discovery.objectives-base-url:http://localhost:8088}") String objectivesBaseUrl,
            @Value("${uacrf.discovery.adapters.evaluate-objectives:false}") boolean evaluateObjectivesOnIngest) {
        this.ingestionService = ingestionService;
        this.defaultPrometheusUrl = defaultPrometheusUrl == null ? "" : defaultPrometheusUrl.trim();
        this.prometheusClient = RestClient.create();
        this.objectivesClient = RestClient.builder().baseUrl(objectivesBaseUrl).build();
        this.evaluateObjectivesOnIngest = evaluateObjectivesOnIngest;
    }

    @Transactional
    public ObservabilityIngestResult importPrometheusSli(PrometheusSliImportRequest req) {
        List<ObservationDto> created = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        String serviceCid = canonicalServiceId(req.serviceCanonicalId());
        int maxFreshness = req.maxFreshnessSeconds() != null ? req.maxFreshnessSeconds() : DEFAULT_MAX_FRESHNESS_SECONDS;
        int freshnessAge = req.freshnessAgeSeconds() != null ? req.freshnessAgeSeconds() : 0;

        if (freshnessAge > maxFreshness) {
            warnings.add("STALE_TELEMETRY:Prometheus SLI sample age (" + freshnessAge + "s) exceeds threshold (" + maxFreshness + "s)");
        }

        // Optional live pull from Prometheus HTTP API when endpoint + promql are provided
        if (Boolean.TRUE.equals(req.allowLivePull()) && req.promql() != null && !req.promql().isBlank()) {
            String baseUrl = req.prometheusBaseUrl() != null && !req.prometheusBaseUrl().isBlank()
                    ? req.prometheusBaseUrl().trim()
                    : defaultPrometheusUrl;
            if (baseUrl.isBlank()) {
                warnings.add("UNKNOWN_PROMETHEUS_ENDPOINT:Live pull requested without prometheusBaseUrl");
            } else {
                try {
                    JsonNode promJson = prometheusClient.get()
                            .uri(baseUrl + "/api/v1/query?query={q}", req.promql())
                            .retrieve()
                            .body(JsonNode.class);
                    created.addAll(ingestPrometheusVector(req.tenantId(), req.environmentId(), serviceCid,
                            promJson, "PROMETHEUS_HTTP_API", warnings));
                } catch (Exception ex) {
                    warnings.add("PROMETHEUS_UNREACHABLE:" + ex.getClass().getSimpleName());
                }
            }
        }

        if (req.promResult() != null && !req.promResult().isNull()) {
            created.addAll(ingestPrometheusVector(req.tenantId(), req.environmentId(), serviceCid,
                    req.promResult(), "PROMETHEUS_PUSH", warnings));
        }

        if (req.availabilityPct() != null) {
            String severity = freshnessAge > maxFreshness ? "UNKNOWN"
                    : (req.availabilityPct() < AVAILABILITY_SLO_THRESHOLD ? "CRITICAL" : "INFO");
            created.add(ingestMetric(req.tenantId(), req.environmentId(), serviceCid, "PROMETHEUS",
                    "SLI_AVAILABILITY", "sli_availability_pct", req.availabilityPct(), "%",
                    AVAILABILITY_SLO_THRESHOLD, severity, "PROMETHEUS_SLI",
                    Map.of("freshnessAgeSec", String.valueOf(freshnessAge), "sourceSystem", "prometheus")));
        }
        if (req.errorRatePct() != null) {
            String severity = freshnessAge > maxFreshness ? "UNKNOWN"
                    : (req.errorRatePct() > ERROR_RATE_THRESHOLD_PCT ? "HIGH" : "INFO");
            created.add(ingestMetric(req.tenantId(), req.environmentId(), serviceCid, "PROMETHEUS",
                    "SLI_ERROR_RATE", "http_5xx_error_rate_pct", req.errorRatePct(), "%",
                    ERROR_RATE_THRESHOLD_PCT, severity, "PROMETHEUS_SLI",
                    Map.of("freshnessAgeSec", String.valueOf(freshnessAge), "sourceSystem", "prometheus")));
        }
        if (req.p99LatencyMs() != null) {
            String severity = freshnessAge > maxFreshness ? "UNKNOWN"
                    : (req.p99LatencyMs() > LATENCY_P99_THRESHOLD_MS ? "MEDIUM" : "INFO");
            created.add(ingestMetric(req.tenantId(), req.environmentId(), serviceCid, "PROMETHEUS",
                    "SLI_LATENCY", "http_request_p99_ms", req.p99LatencyMs(), "ms",
                    LATENCY_P99_THRESHOLD_MS, severity, "PROMETHEUS_SLI",
                    Map.of("freshnessAgeSec", String.valueOf(freshnessAge), "sourceSystem", "prometheus")));
        }

        if (created.isEmpty()) {
            warnings.add("NO_OBSERVED_SLI:Zero-Assumption hold active; missing Prometheus samples map to UNKNOWN");
        }

        String evalState = maybeEvaluateObjectives(req.tenantId(), req.environmentId(), serviceCid,
                req.availabilityPct(), req.errorRatePct(), freshnessAge, created);

        return new ObservabilityIngestResult(
                "PROMETHEUS_SLI",
                serviceCid,
                created.size(),
                evalState,
                warnings,
                created,
                Instant.now()
        );
    }

    @Transactional
    public ObservabilityIngestResult importDatadogSli(DatadogSliImportRequest req) {
        List<ObservationDto> created = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        String serviceCid = canonicalServiceId(req.serviceCanonicalId());
        int freshnessAge = req.freshnessAgeSeconds() != null ? req.freshnessAgeSeconds() : 0;

        if (req.series() != null) {
            for (DatadogSeriesPoint point : req.series()) {
                if (point.metric() == null || point.value() == null) {
                    continue;
                }
                String severity = freshnessAge > DEFAULT_MAX_FRESHNESS_SECONDS ? "UNKNOWN"
                        : (point.threshold() != null && point.value() > point.threshold() ? "HIGH" : "INFO");
                created.add(ingestMetric(req.tenantId(), req.environmentId(), serviceCid, "DATADOG",
                        "SLI_METRIC", point.metric(), point.value(), point.unit(), point.threshold(),
                        severity, "DATADOG_SLI",
                        Map.of("scope", point.scope() != null ? point.scope() : "env:prod", "sourceSystem", "datadog")));
            }
        }
        if (req.availabilityPct() != null) {
            String severity = freshnessAge > DEFAULT_MAX_FRESHNESS_SECONDS ? "UNKNOWN"
                    : (req.availabilityPct() < AVAILABILITY_SLO_THRESHOLD ? "CRITICAL" : "INFO");
            created.add(ingestMetric(req.tenantId(), req.environmentId(), serviceCid, "DATADOG",
                    "SLI_AVAILABILITY", "datadog.slo.availability_pct", req.availabilityPct(), "%",
                    AVAILABILITY_SLO_THRESHOLD, severity, "DATADOG_SLI",
                    Map.of("sourceSystem", "datadog", "freshnessAgeSec", String.valueOf(freshnessAge))));
        }

        if (created.isEmpty()) {
            warnings.add("NO_OBSERVED_DATADOG_SERIES:Missing series values default to UNKNOWN");
        }

        String evalState = maybeEvaluateObjectives(req.tenantId(), req.environmentId(), serviceCid,
                req.availabilityPct(), null, freshnessAge, created);

        return new ObservabilityIngestResult(
                "DATADOG_SLI",
                serviceCid,
                created.size(),
                evalState,
                warnings,
                created,
                Instant.now()
        );
    }

    @Transactional
    public ObservabilityIngestResult ingestPagerDutyWebhook(PagerDutyWebhookRequest req) {
        List<ObservationDto> created = new ArrayList<>();
        String serviceCid = canonicalServiceId(req.serviceCanonicalId() != null && !req.serviceCanonicalId().isBlank()
                ? req.serviceCanonicalId()
                : slugToUrn(req.serviceSummary()));
        String urgency = req.urgency() != null ? req.urgency().toUpperCase(Locale.ROOT) : "HIGH";
        String severity = "incident.resolved".equalsIgnoreCase(req.eventType())
                ? "INFO"
                : ("HIGH".equals(urgency) || "CRITICAL".equals(urgency) ? "CRITICAL" : "MEDIUM");
        double val = "incident.resolved".equalsIgnoreCase(req.eventType()) ? 0.0 : 1.0;

        created.add(ingestMetric(req.tenantId(), req.environmentId(), serviceCid, "PAGERDUTY",
                "INCIDENT_SIGNAL", "pagerduty." + (req.eventType() != null ? req.eventType() : "incident.triggered"),
                val, "flag", 0.0, severity, "PAGERDUTY_WEBHOOK",
                Map.of(
                        "incidentId", safeText(req.incidentId()),
                        "urgency", urgency,
                        "status", safeText(req.status()),
                        "title", safeText(req.title())
                )));

        return new ObservabilityIngestResult(
                "PAGERDUTY_WEBHOOK",
                serviceCid,
                created.size(),
                "INCIDENT_RECORDED_AWAITING_PROBE",
                List.of(),
                created,
                Instant.now()
        );
    }

    @Transactional
    public ObservabilityIngestResult ingestTraversalWebhook(TraversalAiSreWebhookRequest req) {
        List<ObservationDto> created = new ArrayList<>();
        String serviceCid = canonicalServiceId(req.serviceCanonicalId());
        double confidence = req.confidence() != null ? Math.max(0.0, Math.min(1.0, req.confidence())) : 0.0;
        String severity = req.severity() != null && !req.severity().isBlank()
                ? req.severity().toUpperCase(Locale.ROOT)
                : (confidence >= 0.75 ? "HIGH" : "MEDIUM");

        Map<String, String> dims = new LinkedHashMap<>();
        dims.put("incidentId", safeText(req.incidentId()));
        dims.put("hypothesis", safeText(req.rootCauseHypothesis()));
        dims.put("suspectedDependency", safeText(req.suspectedDependencyCanonicalId()));
        dims.put("recommendedAction", safeText(req.recommendedAction()));
        // Strict governance boundary: AI triage is advisory context only; autonomous recovery still requires UACRF P1-P7 & HITL.
        dims.put("governanceClassification", "AI_HYPOTHESIS_UNVERIFIED");

        created.add(ingestMetric(req.tenantId(), req.environmentId(), serviceCid, "TRAVERSAL",
                "AI_SRE_HYPOTHESIS", "traversal.incident.triage_confidence", confidence, "ratio",
                0.70, severity, "TRAVERSAL_AI_SRE", dims));

        return new ObservabilityIngestResult(
                "TRAVERSAL_AI_SRE",
                serviceCid,
                created.size(),
                "AI_HYPOTHESIS_LOGGED_NO_AUTONOMOUS_EXEC",
                List.of("ZERO_ASSUMPTION_BOUNDARY:Traversal AI-SRE hypothesis recorded as advisory input only; recovery remains gated on UACRF certified runbook and P1-P7 authorization."),
                created,
                Instant.now()
        );
    }

    private List<ObservationDto> ingestPrometheusVector(
            UUID tenantId, UUID environmentId, String fallbackServiceCid,
            JsonNode promJson, String source, List<String> warnings) {
        List<ObservationDto> out = new ArrayList<>();
        JsonNode results = promJson.path("data").path("result");
        if (!results.isArray()) {
            warnings.add("PROMETHEUS_EMPTY_VECTOR:Expected data.result[] array");
            return out;
        }
        for (JsonNode item : results) {
            String metricName = item.path("metric").path("__name__").asString("prom_sli_metric");
            String svcLabel = item.path("metric").path("service").asString("");
            String svc = !svcLabel.isBlank() ? canonicalServiceId(svcLabel) : fallbackServiceCid;
            JsonNode valNode = item.path("value");
            if (valNode.isArray() && valNode.size() >= 2) {
                double parsedVal;
                try {
                    parsedVal = Double.parseDouble(valNode.get(1).asString("NaN"));
                } catch (NumberFormatException ignored) {
                    parsedVal = Double.NaN;
                }
                if (!Double.isNaN(parsedVal)) {
                    String severity = metricName.contains("error") && parsedVal > ERROR_RATE_THRESHOLD_PCT
                            ? "HIGH" : "INFO";
                    out.add(ingestMetric(tenantId, environmentId, svc, "PROMETHEUS",
                            "PROMQL_VECTOR", metricName, parsedVal, "unit", null,
                            severity, source, Map.of("sourceSystem", "prometheus")));
                }
            }
        }
        return out;
    }

    private ObservationDto ingestMetric(
            UUID tenantId, UUID environmentId, String serviceCid, String provider,
            String signalType, String metricName, Double value, String unit, Double threshold,
            String severity, String telemetrySource, Map<String, String> dimensions) {
        return ingestionService.ingestObservation(new TelemetryIngestRequest(
                tenantId, environmentId, null, serviceCid, provider,
                signalType, metricName, value, unit, threshold, severity, telemetrySource, dimensions
        ));
    }

    private String maybeEvaluateObjectives(
            UUID tenantId, UUID environmentId, String serviceCid,
            Double availabilityPct, Double errorRatePct, int freshnessAgeSec,
            List<ObservationDto> created) {
        if (!evaluateObjectivesOnIngest || created.isEmpty()) {
            return freshnessAgeSec > DEFAULT_MAX_FRESHNESS_SECONDS ? "STALE_HELD_UNKNOWN" : "INGESTED_NORMALIZED";
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("tenantId", tenantId);
            body.put("environmentId", environmentId);
            body.put("serviceCanonicalId", serviceCid);
            body.put("availabilityPct", availabilityPct);
            body.put("errorRatePct", errorRatePct);
            body.put("telemetryAgeSeconds", freshnessAgeSec);
            body.put("telemetrySource", created.getFirst().telemetrySource());
            @SuppressWarnings("unchecked")
            Map<String, Object> resp = objectivesClient.post()
                    .uri("/v1/control/evaluate-telemetry")
                    .body(body)
                    .retrieve()
                    .body(Map.class);
            return resp != null ? String.valueOf(resp.getOrDefault("overallState", "EVALUATED")) : "EVALUATED";
        } catch (Exception ex) {
            return "INGESTED_OBJECTIVES_DEFERRED";
        }
    }

    private static String canonicalServiceId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "urn:uacrf:svc:unknown";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        return trimmed.startsWith("urn:") ? trimmed : "urn:uacrf:svc:" + trimmed.replaceAll("[^a-z0-9-]+", "-");
    }

    private static String slugToUrn(String summary) {
        if (summary == null || summary.isBlank()) {
            return "urn:uacrf:svc:unknown";
        }
        return "urn:uacrf:svc:" + summary.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
    }

    private static String safeText(String value) {
        return value == null ? "" : value.trim();
    }

    public record PrometheusSliImportRequest(
            UUID tenantId,
            UUID environmentId,
            String serviceCanonicalId,
            Double availabilityPct,
            Double errorRatePct,
            Double p99LatencyMs,
            Integer freshnessAgeSeconds,
            Integer maxFreshnessSeconds,
            String prometheusBaseUrl,
            String promql,
            Boolean allowLivePull,
            JsonNode promResult
    ) {
    }

    public record DatadogSeriesPoint(
            String metric,
            Double value,
            String unit,
            Double threshold,
            String scope
    ) {
    }

    public record DatadogSliImportRequest(
            UUID tenantId,
            UUID environmentId,
            String serviceCanonicalId,
            Double availabilityPct,
            Integer freshnessAgeSeconds,
            List<DatadogSeriesPoint> series
    ) {
    }

    public record PagerDutyWebhookRequest(
            UUID tenantId,
            UUID environmentId,
            String eventType,
            String incidentId,
            String serviceCanonicalId,
            String serviceSummary,
            String urgency,
            String status,
            String title
    ) {
    }

    public record TraversalAiSreWebhookRequest(
            UUID tenantId,
            UUID environmentId,
            String incidentId,
            String serviceCanonicalId,
            String suspectedDependencyCanonicalId,
            String rootCauseHypothesis,
            Double confidence,
            String severity,
            String recommendedAction
    ) {
    }

    public record ObservabilityIngestResult(
            String adapterKey,
            String serviceCanonicalId,
            int observationsIngested,
            String evaluationOutcome,
            List<String> warnings,
            List<ObservationDto> observations,
            Instant ingestedAt
    ) {
    }
}
