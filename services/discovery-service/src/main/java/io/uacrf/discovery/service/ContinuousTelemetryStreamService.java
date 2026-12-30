package io.uacrf.discovery.service;

import tools.jackson.databind.JsonNode;
import io.uacrf.contracts.graph.Neo4jOntology;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.discovery.adapter.CloudInventoryPollerGateway;
import io.uacrf.discovery.api.DiscoveryDtos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/**
 * Manages the per-tenant telemetry stream mode toggle (CONTINUOUS_STREAM vs ON_DEMAND_ONLY),
 * scheduled multi-cloud inventory + runtime polling cycles, and OTLP JSON ingestion from
 * deployed microservices via OpenTelemetry Collector.
 */
@Service
public class ContinuousTelemetryStreamService {

    private static final Logger log = LoggerFactory.getLogger(ContinuousTelemetryStreamService.class);
    private static final UUID DEFAULT_LAB_TENANT = UUID.fromString("11111111-1111-7111-8111-111111111111");
    private static final UUID DEFAULT_LAB_ENV = UUID.fromString("22222222-2222-7222-8222-222222222222");

    private final DiscoveryRepository repository;
    private final DiscoveryIngestionService ingestionService;
    private final CloudInventoryPollerGateway inventoryGateway;
    private final PiiPhiScrubber scrubber;
    private final boolean schedulerEnabled;
    private final boolean defaultContinuous;

    public ContinuousTelemetryStreamService(
            DiscoveryRepository repository,
            DiscoveryIngestionService ingestionService,
            CloudInventoryPollerGateway inventoryGateway,
            PiiPhiScrubber scrubber,
            @Value("${uacrf.discovery.streaming.scheduler-enabled:true}") boolean schedulerEnabled,
            @Value("${uacrf.discovery.streaming.default-continuous:false}") boolean defaultContinuous) {
        this.repository = repository;
        this.ingestionService = ingestionService;
        this.inventoryGateway = inventoryGateway;
        this.scrubber = scrubber;
        this.schedulerEnabled = schedulerEnabled;
        this.defaultContinuous = defaultContinuous;
    }

    public TelemetryStreamPolicyDto getPolicy(UUID tenantId, UUID environmentId) {
        return repository.getOrCreateStreamPolicy(tenantId, environmentId, defaultContinuous);
    }

    @Transactional
    public TelemetryStreamPolicyDto updatePolicy(UpdateTelemetryStreamPolicyRequest req) {
        boolean continuous = req.continuousEnabled();
        // Keep OTel ingestion synced with the main continuous-vs-on-demand switch unless explicitly overridden.
        boolean otelEnabled = req.otelIngestEnabled() != null ? req.otelIngestEnabled() : continuous;
        int intervalSec = req.pollIntervalSeconds() != null ? Math.max(10, Math.min(3600, req.pollIntervalSeconds())) : 60;
        String providers = req.enabledProviders() != null && !req.enabledProviders().isBlank()
                ? req.enabledProviders().trim().toUpperCase(Locale.ROOT)
                : "GCP,AWS,AZURE,OCI";
        String reason = req.reason() != null && !req.reason().isBlank()
                ? req.reason().trim()
                : (continuous ? "Switched to CONTINUOUS_STREAM mode" : "Switched to ON_DEMAND_ONLY mode");
        String updatedBy = req.updatedBy() != null && !req.updatedBy().isBlank()
                ? req.updatedBy().trim()
                : "Operator";

        TelemetryStreamPolicyDto updated = repository.upsertStreamPolicy(
                req.tenantId(), req.environmentId(), continuous, otelEnabled,
                intervalSec, providers, reason, updatedBy
        );
        repository.insertOutbox(
                req.tenantId(), req.environmentId(), "telemetry.stream_policy.updated",
                "TelemetryStreamPolicy", req.environmentId().toString(), UUID.randomUUID(), CanonicalJson.toJson(updated)
        );
        return updated;
    }

    @Scheduled(fixedDelayString = "${uacrf.discovery.streaming.tick-ms:15000}")
    public void runScheduledPollingCycle() {
        if (!schedulerEnabled) {
            return;
        }
        Instant now = Instant.now();
        for (TelemetryStreamPolicyDto policy : repository.listContinuousStreamPolicies()) {
            if (!policy.continuousEnabled()) {
                continue;
            }
            if (policy.lastStreamRunAt() != null
                    && now.isBefore(policy.lastStreamRunAt().plusSeconds(policy.pollIntervalSeconds()))) {
                continue;
            }
            try {
                executeCycleForPolicy(policy, now);
            } catch (Exception ex) {
                log.warn("Continuous stream cycle error for tenant={} env={}: {}",
                        policy.tenantId(), policy.environmentId(), ex.getMessage());
            }
        }
    }

    public ContinuousStreamTickResult triggerCycle(UUID tenantId, UUID environmentId, boolean force) {
        TelemetryStreamPolicyDto policy = getPolicy(tenantId, environmentId);
        Instant now = Instant.now();
        if (!policy.continuousEnabled() && !force) {
            return new ContinuousStreamTickResult(
                    tenantId, environmentId, policy.streamMode(), false, 0, 0, 0, 0,
                    "Skipped automatic stream cycle: telemetry mode is ON_DEMAND_ONLY.", now
            );
        }
        return executeCycleForPolicy(policy, now);
    }

    public OtelBatchIngestResult ingestOtelJson(
            UUID tenantIdOpt, UUID environmentIdOpt, boolean force, JsonNode payload) {
        UUID tenantId = tenantIdOpt != null ? tenantIdOpt : DEFAULT_LAB_TENANT;
        UUID environmentId = environmentIdOpt != null ? environmentIdOpt : DEFAULT_LAB_ENV;
        TelemetryStreamPolicyDto policy = getPolicy(tenantId, environmentId);
        if (!policy.otelIngestEnabled() && !force) {
            return new OtelBatchIngestResult(
                    policy.streamMode(), false, 0, 0,
                    "OTel stream ingestion skipped while telemetry mode is ON_DEMAND_ONLY (pass force=true or toggle CONTINUOUS_STREAM)."
            );
        }
        if (payload == null || payload.isMissingNode() || payload.isNull()) {
            return new OtelBatchIngestResult(policy.streamMode(), true, 0, 0, "Empty OTLP payload.");
        }

        Instant now = Instant.now();
        List<ObservationDto> observations = new ArrayList<>();
        List<DiscoveredEdgeDto> edges = new ArrayList<>();

        parseResourceMetrics(tenantId, environmentId, payload.path("resourceMetrics"), now, observations, edges);
        parseResourceLogs(tenantId, environmentId, payload.path("resourceLogs"), now, observations, edges);
        parseResourceSpans(tenantId, environmentId, payload.path("resourceSpans"), now, observations, edges);

        ingestionService.recordStreamedBatch(tenantId, environmentId, "OTEL", "OTEL_STREAM", observations, edges);
        return new OtelBatchIngestResult(
                policy.streamMode(), true, observations.size(), edges.size(),
                "Ingested live OpenTelemetry signals cleanly with PII scrubbing and graph correlation."
        );
    }

    private ContinuousStreamTickResult executeCycleForPolicy(TelemetryStreamPolicyDto policy, Instant now) {
        List<String> requestedProviders = Arrays.stream(policy.enabledProviders().split(","))
                .map(s -> s.trim().toUpperCase(Locale.ROOT))
                .filter(s -> !s.isBlank())
                .toList();
        List<ConnectionDto> allConnections = repository.listConnections(policy.tenantId(), policy.environmentId());

        int polled = 0;
        int assets = 0;
        int obs = 0;
        int edges = 0;
        List<String> errors = new ArrayList<>();

        for (String provider : requestedProviders) {
            if (!isInventoryProfileEnabled(provider)) {
                continue;
            }
            List<ConnectionDto> providerConns = allConnections.stream()
                    .filter(c -> provider.equalsIgnoreCase(c.provider()))
                    .filter(ConnectionDto::continuousEnabled)
                    .toList();
            if (providerConns.isEmpty()) {
                polled++;
                try {
                    var inv = ingestionService.pollCloudInventory(
                            new InventoryPollRequest(policy.tenantId(), policy.environmentId(), provider, "*"));
                    assets += inv.assetsNormalized();
                    obs += inv.observations().size();
                    edges += inv.edges().size();
                    obs += pollProviderRuntimeTelemetry(policy.tenantId(), policy.environmentId(), provider, null, null);
                } catch (Exception ex) {
                    errors.add(provider + ":" + ex.getClass().getSimpleName());
                }
                continue;
            }

            boolean regionalInventory = "AWS".equals(provider) || "OCI".equals(provider);
            for (ConnectionDto conn : providerConns) {
                List<String> regions = parseRegions(conn.regions());
                if (regionalInventory) {
                    for (String region : regions) {
                        polled++;
                        try {
                            var inv = ingestionService.pollCloudInventory(new InventoryPollRequest(
                                    policy.tenantId(), policy.environmentId(), provider, "*",
                                    conn.connectionId(), region, conn.externalAccountId(),
                                    conn.roleArnOrProfile(), conn.externalId()));
                            assets += inv.assetsNormalized();
                            obs += inv.observations().size();
                            edges += inv.edges().size();
                            obs += pollProviderRuntimeTelemetry(
                                    policy.tenantId(), policy.environmentId(), provider, conn, region);
                        } catch (Exception ex) {
                            String regTag = region != null ? "@" + region : "";
                            errors.add(provider + "[" + conn.connectionName() + regTag + "]:" + ex.getClass().getSimpleName());
                        }
                    }
                } else {
                    polled++;
                    String primaryRegion = regions.get(0);
                    try {
                        var inv = ingestionService.pollCloudInventory(new InventoryPollRequest(
                                policy.tenantId(), policy.environmentId(), provider, "*",
                                conn.connectionId(), primaryRegion, conn.externalAccountId(),
                                conn.roleArnOrProfile(), conn.externalId()));
                        assets += inv.assetsNormalized();
                        obs += inv.observations().size();
                        edges += inv.edges().size();
                        obs += pollProviderRuntimeTelemetry(
                                policy.tenantId(), policy.environmentId(), provider, conn, primaryRegion);
                    } catch (Exception ex) {
                        errors.add(provider + "[" + conn.connectionName() + "]:" + ex.getClass().getSimpleName());
                    }
                }
            }
        }

        String status = errors.isEmpty()
                ? (polled > 0 ? "STREAMING_OK" : "STANDBY_NO_LIVE_ADAPTERS")
                : "PARTIAL_ERROR";
        String summary = polled == 0
                ? "Continuous mode active; no cloud adapters currently have enabled=true credentials configured."
                : String.format("Polled %d cloud adapter scope(s): %d assets, %d observations, %d edges%s",
                polled, assets, obs, edges, errors.isEmpty() ? "" : " (errors: " + String.join(", ", errors) + ")");
        if (summary.length() > 250) {
            summary = summary.substring(0, 247) + "...";
        }
        repository.updateStreamRunStatus(policy.tenantId(), policy.environmentId(), now, status, summary);

        repository.insertOutbox(
                policy.tenantId(), policy.environmentId(), "telemetry.continuous_stream.tick",
                "TelemetryStreamPolicy", policy.environmentId().toString(), UUID.randomUUID(),
                CanonicalJson.toJson(Map.of(
                        "streamMode", policy.streamMode(),
                        "providersPolled", polled,
                        "assetsNormalized", assets,
                        "observationsIngested", obs,
                        "edgesDiscovered", edges,
                        "status", status
                ))
        );

        return new ContinuousStreamTickResult(
                policy.tenantId(), policy.environmentId(), policy.streamMode(), true,
                polled, assets, obs, edges, summary, now
        );
    }

    private boolean isInventoryProfileEnabled(String provider) {
        try {
            return inventoryGateway.getProfile(provider).enabled();
        } catch (Exception ignored) {
            return false;
        }
    }

    private int pollProviderRuntimeTelemetry(
            UUID tenantId, UUID environmentId, String provider, ConnectionDto conn, String region) {
        String extAccount = conn != null ? trimToNull(conn.externalAccountId()) : null;
        String compartmentOrScope = conn != null ? trimToNull(conn.compartmentOrScope()) : null;
        String roleOrProfile = conn != null ? trimToNull(conn.roleArnOrProfile()) : null;
        String externalId = conn != null ? trimToNull(conn.externalId()) : null;
        return switch (provider) {
            case "GCP" -> ingestionService.pollGcpRuntimeTelemetry(
                    new GcpRuntimeTelemetryPollRequest(tenantId, environmentId, extAccount, null, true, true, 15, true))
                    .observations().size();
            case "AWS" -> ingestionService.pollAwsRuntimeTelemetry(
                    new AwsRuntimeTelemetryPollRequest(
                            tenantId, environmentId, trimToNull(region), null, true, true, 15, true, roleOrProfile, externalId))
                    .observations().size();
            case "AZURE" -> ingestionService.pollAzureRuntimeTelemetry(
                    new AzureRuntimeTelemetryPollRequest(tenantId, environmentId, extAccount, compartmentOrScope, true, true, 15, true))
                    .observations().size();
            case "OCI" -> ingestionService.pollOciRuntimeTelemetry(
                    new OciRuntimeTelemetryPollRequest(
                            tenantId, environmentId, trimToNull(region), compartmentOrScope, true, true, 15, true, roleOrProfile, extAccount))
                    .observations().size();
            default -> 0;
        };
    }

    private static List<String> parseRegions(String rawRegions) {
        if (rawRegions == null || rawRegions.isBlank()) {
            return Collections.singletonList(null);
        }
        List<String> list = Arrays.stream(rawRegions.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .toList();
        return list.isEmpty() ? Collections.singletonList(null) : list;
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private void parseResourceMetrics(
            UUID tenantId, UUID environmentId, JsonNode resourceMetrics, Instant now,
            List<ObservationDto> observations, List<DiscoveredEdgeDto> edges) {
        if (resourceMetrics == null || !resourceMetrics.isArray()) {
            return;
        }
        for (JsonNode rm : resourceMetrics) {
            Map<String, String> resAttrs = extractAttributes(rm.path("resource").path("attributes"));
            String serviceName = resolveOtelServiceName(resAttrs);
            String serviceCanonicalId = resolveOtelCanonicalId(resAttrs, serviceName);
            String provider = resAttrs.getOrDefault("cloud.provider", "OTEL").toUpperCase(Locale.ROOT);
            emitPlacementEdges(tenantId, environmentId, serviceCanonicalId, provider, resAttrs, now, edges);

            for (JsonNode sm : rm.path("scopeMetrics")) {
                for (JsonNode m : sm.path("metrics")) {
                    String metricName = scrubber.scrubText(textOrDefault(m.path("name"), "otel.metric")).sanitizedText();
                    String unit = textOrDefault(m.path("unit"), "1");
                    JsonNode points = m.has("gauge")
                            ? m.path("gauge").path("dataPoints")
                            : m.path("sum").path("dataPoints");
                    for (JsonNode dp : points) {
                        double val = dp.has("asDouble") ? dp.path("asDouble").asDouble() : dp.path("asInt").asDouble(0.0);
                        String rawRef = "otel://metrics/" + slug(serviceName) + "/" + metricName;
                        observations.add(buildObservation(
                                tenantId, environmentId, serviceCanonicalId, provider,
                                "OTEL_METRIC", metricName, val, unit, "INFO", rawRef,
                                Map.of("serviceName", serviceName, "metric", metricName, "value", val), now
                        ));
                    }
                }
            }
        }
    }

    private void parseResourceLogs(
            UUID tenantId, UUID environmentId, JsonNode resourceLogs, Instant now,
            List<ObservationDto> observations, List<DiscoveredEdgeDto> edges) {
        if (resourceLogs == null || !resourceLogs.isArray()) {
            return;
        }
        for (JsonNode rl : resourceLogs) {
            Map<String, String> resAttrs = extractAttributes(rl.path("resource").path("attributes"));
            String serviceName = resolveOtelServiceName(resAttrs);
            String serviceCanonicalId = resolveOtelCanonicalId(resAttrs, serviceName);
            String provider = resAttrs.getOrDefault("cloud.provider", "OTEL").toUpperCase(Locale.ROOT);
            emitPlacementEdges(tenantId, environmentId, serviceCanonicalId, provider, resAttrs, now, edges);

            for (JsonNode sl : rl.path("scopeLogs")) {
                for (JsonNode lr : sl.path("logRecords")) {
                    String sevText = textOrDefault(lr.path("severityText"), "INFO").toUpperCase(Locale.ROOT);
                    String severity = (sevText.contains("ERR") || sevText.contains("FATAL")) ? "HIGH"
                            : (sevText.contains("WARN") ? "WARN" : "INFO");
                    String body = scrubber.scrubText(textOrDefault(lr.path("body").path("stringValue"), "")).sanitizedText();
                    observations.add(buildObservation(
                            tenantId, environmentId, serviceCanonicalId, provider,
                            "OTEL_LOG", "otel.log." + sevText.toLowerCase(Locale.ROOT), 1.0, "event", severity,
                            truncate(body.isBlank() ? "otel-log-event" : body, 220),
                            Map.of("serviceName", serviceName, "severity", sevText, "body", body), now
                    ));
                }
            }
        }
    }

    private void parseResourceSpans(
            UUID tenantId, UUID environmentId, JsonNode resourceSpans, Instant now,
            List<ObservationDto> observations, List<DiscoveredEdgeDto> edges) {
        if (resourceSpans == null || !resourceSpans.isArray()) {
            return;
        }
        for (JsonNode rs : resourceSpans) {
            Map<String, String> resAttrs = extractAttributes(rs.path("resource").path("attributes"));
            String serviceName = resolveOtelServiceName(resAttrs);
            String serviceCanonicalId = resolveOtelCanonicalId(resAttrs, serviceName);
            String provider = resAttrs.getOrDefault("cloud.provider", "OTEL").toUpperCase(Locale.ROOT);
            emitPlacementEdges(tenantId, environmentId, serviceCanonicalId, provider, resAttrs, now, edges);

            for (JsonNode ss : rs.path("scopeSpans")) {
                for (JsonNode span : ss.path("spans")) {
                    String spanName = scrubber.scrubText(textOrDefault(span.path("name"), "span")).sanitizedText();
                    Map<String, String> spanAttrs = extractAttributes(span.path("attributes"));
                    boolean isErr = span.path("status").path("code").asInt(0) == 2;
                    observations.add(buildObservation(
                            tenantId, environmentId, serviceCanonicalId, provider,
                            "OTEL_SPAN", "otel.span." + slug(spanName), isErr ? 1.0 : 0.0, "error_flag",
                            isErr ? "HIGH" : "INFO",
                            "otel://spans/" + slug(serviceName) + "/" + spanName,
                            Map.of("serviceName", serviceName, "spanName", spanName, "error", isErr), now
                    ));

                    String peerService = spanAttrs.getOrDefault("peer.service", spanAttrs.getOrDefault("rpc.service", ""));
                    if (!peerService.isBlank() && !peerService.contains("[REDACTED_")) {
                        String peerCanonicalId = peerService.startsWith("urn:")
                                ? peerService.toLowerCase(Locale.ROOT)
                                : "urn:uacrf:svc:" + slug(peerService);
                        edges.add(buildEdge(tenantId, environmentId, serviceCanonicalId, "Service", serviceCanonicalId,
                                Neo4jOntology.RelationshipType.CALLS.name(),
                                peerCanonicalId, Neo4jOntology.NodeLabel.Service.name(),
                                peerService, "MANDATORY", now));
                    }
                    String dbSystem = spanAttrs.getOrDefault("db.system", "");
                    if (!dbSystem.isBlank() && !dbSystem.contains("[REDACTED_")) {
                        String dbTarget = spanAttrs.getOrDefault("db.name", spanAttrs.getOrDefault("server.address", dbSystem));
                        if (!dbTarget.contains("[REDACTED_")) {
                            edges.add(buildEdge(tenantId, environmentId, serviceCanonicalId, "Service", serviceCanonicalId,
                                    Neo4jOntology.RelationshipType.READS_FROM.name(),
                                    "urn:uacrf:db:" + slug(dbTarget), Neo4jOntology.NodeLabel.Database.name(),
                                    dbTarget + " (" + dbSystem + ")", "MANDATORY", now));
                        }
                    }
                    String bucket = firstNonBlank(
                            spanAttrs.get("aws.s3.bucket"), spanAttrs.get("gcp.gcs.bucket"), spanAttrs.get("oci.bucket"));
                    if (!bucket.isBlank() && !bucket.contains("[REDACTED_")) {
                        edges.add(buildEdge(tenantId, environmentId, serviceCanonicalId, "Service", serviceCanonicalId,
                                Neo4jOntology.RelationshipType.READS_FROM.name(),
                                "urn:uacrf:datastore:" + slug(bucket), Neo4jOntology.NodeLabel.DataStore.name(),
                                bucket, "MANDATORY", now));
                    }
                }
            }
        }
    }

    private void emitPlacementEdges(
            UUID tenantId, UUID environmentId, String serviceCanonicalId, String provider,
            Map<String, String> resAttrs, Instant now, List<DiscoveredEdgeDto> edges) {
        String cluster = resAttrs.getOrDefault("k8s.cluster.name", "");
        if (!cluster.isBlank()) {
            edges.add(buildEdge(tenantId, environmentId, serviceCanonicalId, "Service", serviceCanonicalId,
                    Neo4jOntology.RelationshipType.DEPLOYED_IN.name(),
                    "urn:uacrf:cloud:" + slug(provider) + ":" + slug(cluster),
                    Neo4jOntology.NodeLabel.Cluster.name(), cluster, "MANDATORY", now));
        }
        String host = firstNonBlank(resAttrs.get("host.id"), resAttrs.get("faas.name"));
        if (!host.isBlank()) {
            edges.add(buildEdge(tenantId, environmentId, serviceCanonicalId, "Service", serviceCanonicalId,
                    Neo4jOntology.RelationshipType.RUNS_ON.name(),
                    "urn:uacrf:cloud:" + slug(provider) + ":" + slug(host),
                    Neo4jOntology.NodeLabel.ComputeNode.name(), host, "MANDATORY", now));
        }
    }

    private Map<String, String> extractAttributes(JsonNode attrsNode) {
        if (attrsNode == null || attrsNode.isMissingNode() || attrsNode.isNull()) {
            return Map.of();
        }
        Map<String, String> result = new LinkedHashMap<>();
        if (attrsNode.isArray()) {
            for (JsonNode entry : attrsNode) {
                String k = textOrDefault(entry.path("key"), "");
                JsonNode v = entry.path("value");
                String rawVal = "";
                if (v.has("stringValue")) {
                    rawVal = textOrDefault(v.path("stringValue"), "");
                } else if (v.has("intValue")) {
                    rawVal = textOrDefault(v.path("intValue"), "");
                } else if (v.has("doubleValue")) {
                    rawVal = textOrDefault(v.path("doubleValue"), "");
                } else if (v.has("boolValue")) {
                    rawVal = textOrDefault(v.path("boolValue"), "");
                }
                if (!k.isBlank() && !rawVal.isBlank()) {
                    result.put(k.trim(), scrubber.scrubText(rawVal).sanitizedText());
                }
            }
        } else if (attrsNode.isObject()) {
            attrsNode.properties().forEach(e -> {
                String v = e.getValue().asString("");
                if (!v.isBlank()) {
                    result.put(e.getKey().trim(), scrubber.scrubText(v).sanitizedText());
                }
            });
        }
        return result;
    }

    private ObservationDto buildObservation(
            UUID tenantId, UUID environmentId, String subjectCanonicalId, String provider,
            String signalType, String metricName, double val, String unit, String severity,
            String rawRef, Map<String, Object> digestMap, Instant now) {
        String digest = CanonicalJson.digestObject(digestMap);
        return new ObservationDto(
                UUID.randomUUID(), tenantId, environmentId, null, subjectCanonicalId,
                provider, signalType, metricName, val, unit, null, severity,
                "OTEL_STREAM", digest, rawRef, now, now
        );
    }

    private DiscoveredEdgeDto buildEdge(
            UUID tenantId, UUID environmentId, String srcId, String srcLabel, String srcDisplay,
            String relType, String tgtId, String tgtLabel, String tgtDisplay, String importance, Instant now) {
        return new DiscoveredEdgeDto(
                UUID.randomUUID(), tenantId, environmentId, srcId, srcLabel, srcDisplay,
                relType, tgtId, tgtLabel, tgtDisplay, importance, "CONFIRMED",
                "OpenTelemetry OTLP Stream", false, "OTEL_STREAM", now
        );
    }

    private String resolveOtelServiceName(Map<String, String> resAttrs) {
        String raw = firstNonBlank(resAttrs.get("service.name"), resAttrs.get("k8s.deployment.name"));
        return raw.isBlank() || raw.contains("[REDACTED_") ? "otel-workload" : raw;
    }

    private String resolveOtelCanonicalId(Map<String, String> resAttrs, String serviceName) {
        String explicit = firstNonBlank(resAttrs.get("uacrf.service.canonical_id"), resAttrs.get("service.canonical_id"));
        if (explicit.startsWith("urn:") && !explicit.contains("[REDACTED_")) {
            return explicit.toLowerCase(Locale.ROOT);
        }
        return "urn:uacrf:svc:" + slug(serviceName);
    }

    private static String textOrDefault(JsonNode node, String fallback) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return fallback;
        }
        return node.isString() ? node.asString(fallback) : node.toString();
    }

    private static String firstNonBlank(String... candidates) {
        if (candidates == null) {
            return "";
        }
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return "";
    }

    private static String slug(String value) {
        String clean = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        clean = clean.replaceAll("^-+|-+$", "");
        return clean.isBlank() ? "resource" : (clean.length() > 64 ? clean.substring(0, 64) : clean);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }
}
