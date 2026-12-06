package io.uacrf.discovery.service;

import io.uacrf.contracts.graph.Neo4jOntology;
import io.uacrf.crypto.CanonicalJson;
import io.uacrf.discovery.adapter.AwsRuntimeTelemetryPoller;
import io.uacrf.discovery.adapter.AzureRuntimeTelemetryPoller;
import io.uacrf.discovery.adapter.CloudInventoryPollerGateway;
import io.uacrf.discovery.adapter.GcpRuntimeTelemetryPoller;
import io.uacrf.discovery.adapter.OciRuntimeTelemetryPoller;
import io.uacrf.discovery.adapter.SampleLocalScenarioGenerator;
import io.uacrf.discovery.adapter.TelemetryAdapter;
import io.uacrf.discovery.api.DiscoveryDomainException;
import io.uacrf.discovery.api.DiscoveryDtos.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class DiscoveryIngestionService {

    private final DiscoveryRepository repository;
    private final SampleLocalScenarioGenerator sampleGenerator;
    private final CloudInventoryPollerGateway inventoryGateway;
    private final GcpRuntimeTelemetryPoller gcpRuntimePoller;
    private final AwsRuntimeTelemetryPoller awsRuntimePoller;
    private final AzureRuntimeTelemetryPoller azureRuntimePoller;
    private final OciRuntimeTelemetryPoller ociRuntimePoller;
    private final PiiPhiScrubber scrubber;
    private final Map<String, TelemetryAdapter> adapters;
    private RestClient evidenceClient;
    private final RestClient graphClient;
    private final RestClient catalogClient;
    private final boolean forwardDownstream;

    public DiscoveryIngestionService(
            DiscoveryRepository repository,
            SampleLocalScenarioGenerator sampleGenerator,
            CloudInventoryPollerGateway inventoryGateway,
            GcpRuntimeTelemetryPoller gcpRuntimePoller,
            AwsRuntimeTelemetryPoller awsRuntimePoller,
            AzureRuntimeTelemetryPoller azureRuntimePoller,
            OciRuntimeTelemetryPoller ociRuntimePoller,
            PiiPhiScrubber scrubber,
            List<TelemetryAdapter> adapterList,
            @Value("${uacrf.discovery.evidence-base-url}") String evidenceBaseUrl,
            @Value("${uacrf.discovery.graph-base-url}") String graphBaseUrl,
            @Value("${uacrf.discovery.catalog-base-url:http://localhost:8083}") String catalogBaseUrl,
            @Value("${uacrf.discovery.forward-downstream:false}") boolean forwardDownstream) {
        this.repository = repository;
        this.sampleGenerator = sampleGenerator;
        this.inventoryGateway = inventoryGateway;
        this.gcpRuntimePoller = gcpRuntimePoller;
        this.awsRuntimePoller = awsRuntimePoller;
        this.azureRuntimePoller = azureRuntimePoller;
        this.ociRuntimePoller = ociRuntimePoller;
        this.scrubber = scrubber;
        this.adapters = adapterList.stream().collect(Collectors.toMap(
                a -> a.providerKey().toUpperCase(Locale.ROOT), Function.identity(), (a, b) -> a));
        this.evidenceClient = RestClient.builder().baseUrl(evidenceBaseUrl).build();
        this.graphClient = RestClient.builder().baseUrl(graphBaseUrl).build();
        this.catalogClient = RestClient.builder().baseUrl(catalogBaseUrl).build();
        this.forwardDownstream = forwardDownstream;
    }

    public List<ConnectionDto> listConnections(UUID tenantId, UUID environmentId) {
        return repository.listConnections(tenantId, environmentId);
    }

    @Transactional
    public ConnectionDto createConnection(CreateConnectionRequest req) {
        String extId = trimToNull(req.externalId());
        if (extId == null && req.tenantId() != null) {
            extId = "uacrf-" + req.tenantId().toString().substring(0, 8);
        }
        ConnectionDto dto = new ConnectionDto(
                UUID.randomUUID(),
                req.tenantId(),
                req.environmentId(),
                req.connectionName(),
                req.provider() != null ? req.provider().trim().toUpperCase(Locale.ROOT) : "",
                "CONNECTED",
                req.accessLevel(),
                req.telemetrySource() != null ? req.telemetrySource() : "LIVE_ADAPTER",
                req.affectedSource(),
                req.impactNote(),
                "NOT_CONFIGURED",
                Instant.now(),
                trimToNull(req.externalAccountId()),
                trimToNull(req.compartmentOrScope()),
                trimToNull(req.roleArnOrProfile()),
                extId,
                req.regions() != null ? req.regions().trim() : "",
                req.continuousEnabled() == null || req.continuousEnabled()
        );
        return repository.insertConnection(dto);
    }

    @Transactional
    public ObservationDto ingestObservation(TelemetryIngestRequest req) {
        Instant now = Instant.now();
        String sourceTag = req.telemetrySource() != null && !req.telemetrySource().isBlank()
                ? req.telemetrySource() : "LIVE_ADAPTER";
        var scrubbedDims = scrubber.scrubDimensions(req.dimensions());
        var scrubbedReq = new TelemetryIngestRequest(
                req.tenantId(), req.environmentId(), req.serviceId(),
                scrubber.scrubText(req.subjectCanonicalId()).sanitizedText(),
                req.provider(), req.signalType(),
                scrubber.scrubText(req.metricName()).sanitizedText(),
                req.value(), req.unit(), req.threshold(), req.severity(),
                sourceTag, scrubbedDims
        );
        String payloadJson = scrubber.scrubText(CanonicalJson.toJson(scrubbedReq)).sanitizedText();
        String digest = CanonicalJson.digestObject(scrubbedReq);
        ObservationDto obs = new ObservationDto(
                UUID.randomUUID(), req.tenantId(), req.environmentId(), req.serviceId(),
                scrubbedReq.subjectCanonicalId(), req.provider(), req.signalType(), scrubbedReq.metricName(),
                req.value(), req.unit(), req.threshold(), req.severity(),
                sourceTag, digest, "minio://uacrf-raw/" + digest.substring(0, 16),
                now, now
        );
        repository.insertObservation(obs, payloadJson);
        repository.updateConnectionCollection(req.tenantId(), req.environmentId(), req.provider(), now);
        repository.insertOutbox(req.tenantId(), req.environmentId(), "telemetry.observation.ingested",
                "TelemetryObservation", obs.observationId().toString(), UUID.randomUUID(), CanonicalJson.toJson(obs));
        forwardBatchDownstream(req.tenantId(), req.environmentId(), List.of(obs), List.of());
        return obs;
    }

    public void setEvidenceRestClientForTesting(RestClient customClient) {
        this.evidenceClient = customClient;
    }

    public List<Map<String, String>> listRegisteredAdapters() {
        return adapters.values().stream()
                .map(a -> Map.of("providerKey", a.providerKey(), "telemetrySource", a.telemetrySource()))
                .toList();
    }

    @Transactional
    public SampleScenarioResult loadSampleLocalScenario(SampleScenarioRequest req) {
        String key = req.scenarioKey() != null && !req.scenarioKey().isBlank()
                ? req.scenarioKey() : "checkout-defective-deployment-v43";
        var batch = sampleGenerator.collectSnapshot(req.tenantId(), req.environmentId(), key);

        for (ObservationDto obs : batch.observations()) {
            repository.insertObservation(obs, CanonicalJson.toJson(obs));
        }
        for (DiscoveredEdgeDto edge : batch.edges()) {
            Neo4jOntology.requireNodeLabel(edge.sourceLabel());
            Neo4jOntology.requireNodeLabel(edge.targetLabel());
            Neo4jOntology.requireRelationshipType(edge.relationshipType());
            repository.upsertDiscoveredEdge(edge);
        }

        repository.insertOutbox(
                req.tenantId(), req.environmentId(),
                "discovery.sample_local.loaded", "CollectionRun", UUID.randomUUID().toString(),
                UUID.randomUUID(), CanonicalJson.toJson(Map.of(
                        "scenarioKey", key,
                        "telemetrySource", SampleLocalScenarioGenerator.SOURCE_TAG,
                        "observationsCount", batch.observations().size(),
                        "edgesCount", batch.edges().size()
                ))
        );

        forwardBatchDownstream(req.tenantId(), req.environmentId(), batch.observations(), batch.edges());

        return new SampleScenarioResult(
                key,
                SampleLocalScenarioGenerator.SOURCE_TAG,
                "SAMPLE_ONLY",
                batch.observations().size(),
                batch.edges().size(),
                batch.observations(),
                batch.edges(),
                "Illustrative SAMPLE_LOCAL multi-cloud and AI lineage fixture loaded; missing probe evidence remains UNKNOWN per No-Synthetic-Fallback."
        );
    }

    public List<CloudInventoryProfile> listInventoryProfiles() {
        return inventoryGateway.listProfiles();
    }

    public List<ResourceFamilyDescriptor> listResourceFamilies() {
        return inventoryGateway.listResourceFamilies();
    }

    @Transactional
    public InventoryNormalizationResult normalizeInventory(InventoryNormalizeRequest req) {
        Map<String, String> knownAliases = loadKnownAliases(req.tenantId(), req.environmentId());
        var result = inventoryGateway.normalizeBatch(
                req.tenantId(), req.environmentId(), req.provider(), req.telemetrySource(), req.assets(), knownAliases);
        if (req.persist()) {
            persistNormalizedBatch(req.tenantId(), req.environmentId(), result);
        }
        return result;
    }

    @Transactional
    public InventoryNormalizationResult pollCloudInventory(InventoryPollRequest req) {
        Map<String, String> knownAliases = loadKnownAliases(req.tenantId(), req.environmentId());
        CloudScopeOverride scope = resolveScopeOverride(req);
        var result = inventoryGateway.pollAndNormalize(
                req.tenantId(), req.environmentId(), req.provider(), req.scopeFilter(), knownAliases, scope);
        persistNormalizedBatch(req.tenantId(), req.environmentId(), req.connectionId(), result);
        return result;
    }

    private CloudScopeOverride resolveScopeOverride(InventoryPollRequest req) {
        ConnectionDto conn = req.connectionId() != null
                ? repository.findConnection(req.tenantId(), req.environmentId(), req.connectionId()).orElse(null)
                : null;
        String account = firstNonBlank(req.externalAccountId(), conn != null ? conn.externalAccountId() : null);
        String compartment = conn != null ? trimToNull(conn.compartmentOrScope()) : null;
        String roleOrProfile = firstNonBlank(req.roleArnOrProfile(), conn != null ? conn.roleArnOrProfile() : null);
        String externalId = firstNonBlank(req.externalId(), conn != null ? conn.externalId() : null);
        String region = trimToNull(req.region());
        if (region == null && conn != null && conn.regions() != null && !conn.regions().isBlank()) {
            for (String part : conn.regions().split(",")) {
                if (!part.trim().isBlank()) {
                    region = part.trim();
                    break;
                }
            }
        }
        if (account == null && compartment == null && roleOrProfile == null && externalId == null && region == null) {
            return null;
        }
        return new CloudScopeOverride(account, compartment, roleOrProfile, externalId, region);
    }

    private static String firstNonBlank(String primary, String fallback) {
        String p = trimToNull(primary);
        return p != null ? p : trimToNull(fallback);
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    @Transactional
    public RuntimeTelemetryPollResult pollGcpRuntimeTelemetry(GcpRuntimeTelemetryPollRequest req) {
        var result = gcpRuntimePoller.poll(req);
        if (req.persist()) {
            persistRuntimeTelemetry(req.tenantId(), req.environmentId(), "GCP",
                    "discovery.gcp_runtime.polled", result.observations(), Map.of(
                            "provider", "GCP",
                            "projectId", result.projectId(),
                            "metricsCount", result.metricsCount(),
                            "logsCount", result.logsCount()
                    ));
        }
        return result;
    }

    @Transactional
    public AwsRuntimeTelemetryPollResult pollAwsRuntimeTelemetry(AwsRuntimeTelemetryPollRequest req) {
        var result = awsRuntimePoller.poll(req);
        if (req.persist()) {
            persistRuntimeTelemetry(req.tenantId(), req.environmentId(), "AWS",
                    "discovery.aws_runtime.polled", result.observations(), Map.of(
                            "provider", "AWS",
                            "region", result.region(),
                            "metricsCount", result.metricsCount(),
                            "logsCount", result.logsCount()
                    ));
        }
        return result;
    }

    @Transactional
    public AzureRuntimeTelemetryPollResult pollAzureRuntimeTelemetry(AzureRuntimeTelemetryPollRequest req) {
        var result = azureRuntimePoller.poll(req);
        if (req.persist()) {
            persistRuntimeTelemetry(req.tenantId(), req.environmentId(), "AZURE",
                    "discovery.azure_runtime.polled", result.observations(), Map.of(
                            "provider", "AZURE",
                            "subscriptionId", result.subscriptionId(),
                            "metricsCount", result.metricsCount(),
                            "logsCount", result.logsCount()
                    ));
        }
        return result;
    }

    @Transactional
    public OciRuntimeTelemetryPollResult pollOciRuntimeTelemetry(OciRuntimeTelemetryPollRequest req) {
        var result = ociRuntimePoller.poll(req);
        if (req.persist()) {
            persistRuntimeTelemetry(req.tenantId(), req.environmentId(), "OCI",
                    "discovery.oci_runtime.polled", result.observations(), Map.of(
                            "provider", "OCI",
                            "region", result.region(),
                            "compartmentOcid", result.compartmentOcid(),
                            "metricsCount", result.metricsCount(),
                            "logsCount", result.logsCount()
                    ));
        }
        return result;
    }

    private void persistRuntimeTelemetry(UUID tenantId, UUID environmentId, String provider,
                                         String eventType, List<ObservationDto> observations,
                                         Map<String, Object> summaryPayload) {
        for (ObservationDto obs : observations) {
            repository.insertObservation(obs, CanonicalJson.toJson(obs));
        }
        repository.updateConnectionCollection(tenantId, environmentId, provider, Instant.now());
        repository.insertOutbox(tenantId, environmentId, eventType, "CollectionRun",
                UUID.randomUUID().toString(), UUID.randomUUID(), CanonicalJson.toJson(summaryPayload));
        forwardBatchDownstream(tenantId, environmentId, observations, List.of());
    }

    private void persistNormalizedBatch(UUID tenantId, UUID environmentId, InventoryNormalizationResult result) {
        persistNormalizedBatch(tenantId, environmentId, null, result);
    }

    private void persistNormalizedBatch(UUID tenantId, UUID environmentId, UUID connectionId, InventoryNormalizationResult result) {
        for (ObservationDto obs : result.observations()) {
            repository.insertObservation(obs, CanonicalJson.toJson(obs));
        }
        for (DiscoveredEdgeDto edge : result.edges()) {
            Neo4jOntology.requireNodeLabel(edge.sourceLabel());
            Neo4jOntology.requireNodeLabel(edge.targetLabel());
            Neo4jOntology.requireRelationshipType(edge.relationshipType());
            repository.upsertDiscoveredEdge(edge);
        }
        if (connectionId != null) {
            repository.updateConnectionCollectionById(tenantId, environmentId, connectionId, Instant.now());
        } else {
            repository.updateConnectionCollection(tenantId, environmentId, result.provider(), Instant.now());
        }
        repository.insertOutbox(
                tenantId, environmentId,
                "discovery.cloud_inventory.normalized", "CollectionRun", UUID.randomUUID().toString(),
                UUID.randomUUID(), CanonicalJson.toJson(Map.of(
                        "provider", result.provider(),
                        "telemetrySource", result.telemetrySource(),
                        "assetsNormalized", result.assetsNormalized(),
                        "edgesCount", result.edges().size(),
                        "computePlacementsCount", result.computePlacements().size()
                ))
        );
        forwardBatchDownstream(
                tenantId, environmentId, result.observations(), result.edges(),
                result.computePlacements(), result.aliases());
    }

    @Transactional
    public void recordStreamedBatch(
            UUID tenantId, UUID environmentId, String provider, String sourceTag,
            List<ObservationDto> observations, List<DiscoveredEdgeDto> edges) {
        Instant now = Instant.now();
        for (ObservationDto obs : observations) {
            repository.insertObservation(obs, CanonicalJson.toJson(obs));
        }
        for (DiscoveredEdgeDto edge : edges) {
            Neo4jOntology.requireNodeLabel(edge.sourceLabel());
            Neo4jOntology.requireNodeLabel(edge.targetLabel());
            Neo4jOntology.requireRelationshipType(edge.relationshipType());
            repository.upsertDiscoveredEdge(edge);
        }
        if (!observations.isEmpty() || !edges.isEmpty()) {
            repository.updateConnectionCollection(tenantId, environmentId, provider, now);
            repository.insertOutbox(
                    tenantId, environmentId, "telemetry.stream.ingested",
                    "CollectionRun", UUID.randomUUID().toString(), UUID.randomUUID(),
                    CanonicalJson.toJson(Map.of(
                            "provider", provider,
                            "telemetrySource", sourceTag,
                            "observationsCount", observations.size(),
                            "edgesCount", edges.size()
                    ))
            );
            forwardBatchDownstream(tenantId, environmentId, observations, edges, List.of(), List.of());
        }
    }

    private Map<String, String> loadKnownAliases(UUID tenantId, UUID environmentId) {
        if (!forwardDownstream) {
            return Map.of();
        }
        try {
            List<?> rows = catalogClient.get()
                    .uri("/v1/provider-aliases?tenantId=" + tenantId + "&environmentId=" + environmentId)
                    .retrieve()
                    .body(List.class);
            if (rows == null || rows.isEmpty()) {
                return Map.of();
            }
            Map<String, String> aliases = new java.util.LinkedHashMap<>();
            for (Object rowObj : rows) {
                if (rowObj instanceof Map<?, ?> row) {
                    Object providerObj = row.get("cloudProvider");
                    Object resourceObj = row.get("providerResourceId");
                    Object serviceObj = row.get("serviceCanonicalId");
                    if (providerObj != null && resourceObj != null && serviceObj != null) {
                        String key = providerObj.toString().trim().toUpperCase(Locale.ROOT)
                                + "|" + resourceObj.toString().trim();
                        aliases.put(key, serviceObj.toString().trim());
                    }
                }
            }
            return aliases;
        } catch (Exception ignored) {
            return Map.of();
        }
    }

    private void forwardBatchDownstream(UUID tenantId, UUID environmentId,
                                        List<ObservationDto> observations, List<DiscoveredEdgeDto> edges) {
        forwardBatchDownstream(tenantId, environmentId, observations, edges, List.of(), List.of());
    }

    private void forwardBatchDownstream(UUID tenantId, UUID environmentId,
                                        List<ObservationDto> observations, List<DiscoveredEdgeDto> edges,
                                        List<NormalizedComputePlacementDto> placements,
                                        List<NormalizedAliasDto> aliases) {
        if (!forwardDownstream) {
            return;
        }
        try {
            if (!observations.isEmpty()) {
                List<ObservationDto> liveObservations = observations.stream()
                        .filter(o -> !"SAMPLE_LOCAL".equalsIgnoreCase(o.telemetrySource()))
                        .toList();
                if (!liveObservations.isEmpty()) {
                    evidenceClient.post().uri("/v1/evidence/telemetry-batch")
                            .body(Map.of(
                                    "tenantId", tenantId,
                                    "environmentId", environmentId,
                                    "observations", liveObservations
                            ))
                            .retrieve().toBodilessEntity();
                }
            }
            if (!edges.isEmpty()) {
                graphClient.post().uri("/v1/graph/project-edges")
                        .body(Map.of("tenantId", tenantId, "environmentId", environmentId, "edges", edges))
                        .retrieve().toBodilessEntity();
            }
            for (var p : placements) {
                var body = new java.util.LinkedHashMap<String, Object>();
                body.put("tenantId", tenantId);
                body.put("environmentId", environmentId);
                body.put("serviceCanonicalId", p.serviceCanonicalId());
                body.put("cloudProvider", p.cloudProvider());
                body.put("runtimeKind", p.runtimeKind());
                body.put("region", p.region());
                body.put("availabilityZone", p.availabilityZone());
                body.put("failureDomain", p.failureDomain());
                body.put("clusterOrPool", p.clusterOrPool());
                body.put("minCapacity", p.minCapacity());
                body.put("maxCapacity", p.maxCapacity());
                body.put("currentCapacity", p.currentCapacity());
                body.put("autoscalingEnabled", p.autoscalingEnabled());
                catalogClient.post().uri("/v1/compute-placements")
                        .body(body)
                        .retrieve().toBodilessEntity();
            }
            for (var a : aliases) {
                if (a.confidence() < 0.90) {
                    continue;
                }
                try {
                    catalogClient.post().uri("/v1/provider-aliases")
                            .body(Map.of(
                                    "tenantId", tenantId,
                                    "environmentId", environmentId,
                                    "serviceCanonicalId", a.serviceCanonicalId(),
                                    "cloudProvider", a.cloudProvider(),
                                    "providerResourceId", a.providerResourceId(),
                                    "confidence", a.confidence(),
                                    "sourceSystem", a.sourceSystem()
                            ))
                            .retrieve().toBodilessEntity();
                } catch (Exception ignored) {
                    // Ignore 409 ALIAS_CONFLICT when an owner already pinned this resource to another service
                }
            }
        } catch (Exception ignored) {
            // Outbox record preserves durability if downstream is temporarily unavailable
        }
    }

    public List<ObservationDto> listObservations(UUID tenantId, UUID environmentId) {
        return repository.listObservations(tenantId, environmentId);
    }

    public List<DiscoveredEdgeDto> listDiscoveredEdges(UUID tenantId, UUID environmentId) {
        return repository.listDiscoveredEdges(tenantId, environmentId);
    }

    public OnboardingIacPack generateOnboardingPack(String providerRaw, UUID tenantId, String externalAccountId, String regionsRaw) {
        String provider = providerRaw != null ? providerRaw.trim().toUpperCase(Locale.ROOT) : "AWS";
        String extId = "uacrf-" + tenantId.toString().substring(0, 8);
        String acct = externalAccountId != null && !externalAccountId.isBlank() ? externalAccountId.trim() : "<YOUR_ACCOUNT_OR_PROJECT>";
        String region = regionsRaw != null && !regionsRaw.isBlank() ? regionsRaw.split(",")[0].trim() : switch (provider) {
            case "GCP" -> "us-central1";
            case "AZURE" -> "eastus";
            case "OCI" -> "us-ashburn-1";
            default -> "us-east-1";
        };
        return switch (provider) {
            case "GCP" -> new OnboardingIacPack(
                    "GCP", "Terraform HCL (Workload Identity)", "GCP Read-Only Service Account & WIF Binding",
                    extId, "roles/viewer + roles/monitoring.viewer",
                    """
                    resource "google_service_account" "uacrf_reader" {
                      account_id   = "uacrf-readonly"
                      display_name = "UACRF Read-Only Resilience Collector"
                      project      = "%s"
                    }
                    resource "google_project_iam_member" "uacrf_viewer" {
                      for_each = toset(["roles/viewer", "roles/monitoring.viewer", "roles/cloudasset.viewer"])
                      project  = "%s"
                      role     = each.key
                      member   = "serviceAccount:${google_service_account.uacrf_reader.email}"
                    }""".formatted(acct, acct),
                    "terraform apply -var='project_id=" + acct + "' -var='region=" + region + "'"
            );
            case "AZURE" -> new OnboardingIacPack(
                    "AZURE", "Azure Bicep (Managed Reader)", "Azure Read-Only Subscription Role Assignment",
                    extId, "Reader + Monitoring Reader",
                    """
                    targetScope = 'subscription'
                    param uacrfPrincipalId string
                    resource readerRole 'Microsoft.Authorization/roleAssignments@2022-04-01' = {
                      name: guid(subscription().id, uacrfPrincipalId, 'Reader')
                      properties: {
                        roleDefinitionId: subscriptionResourceId('Microsoft.Authorization/roleDefinitions', 'acdd72a7-3385-48ef-bd42-f606fba81ae7')
                        principalId: uacrfPrincipalId
                      }
                    }""",
                    "az deployment sub create --location " + region + " --template-file uacrf-readonly.bicep"
            );
            case "OCI" -> new OnboardingIacPack(
                    "OCI", "OCI Terraform (Read-Only Policy)", "OCI Compartment Read-Only Policy & Principal",
                    extId, "inspect/read all-resources + read metrics",
                    """
                    resource "oci_identity_policy" "uacrf_readonly" {
                      compartment_id = "%s"
                      name           = "uacrf-readonly-collector"
                      description    = "Read-only discovery & metrics access for UACRF (%s)"
                      statements = [
                        "Allow group UACRFReaders to read all-resources in compartment id %s",
                        "Allow group UACRFReaders to read metrics in compartment id %s"
                      ]
                    }""".formatted(acct, extId, acct, acct),
                    "terraform apply -var='compartment_ocid=" + acct + "' -var='region=" + region + "'"
            );
            case "OTEL" -> new OnboardingIacPack(
                    "OTEL", "OpenTelemetry Collector YAML", "Kubernetes / Host OTel Exporter for UACRF Edge",
                    extId, "Metrics + Traces Push (No Admin Privileges)",
                    """
                    exporters:
                      otlphttp/uacrf:
                        endpoint: https://<uacrf-edge-host>/v1/telemetry/otel
                        headers:
                          X-UACRF-Tenant-Id: "%s"
                          X-UACRF-External-Id: "%s"
                    service:
                      pipelines:
                        metrics:
                          exporters: [otlphttp/uacrf]""".formatted(tenantId, extId),
                    "helm upgrade --install uacrf-otel open-telemetry/opentelemetry-collector -f uacrf-otel-values.yaml"
            );
            default -> new OnboardingIacPack(
                    "AWS", "AWS CloudFormation YAML", "AWS Read-Only Cross-Account IAM Role (ExternalId Protected)",
                    extId, "ReadOnlyAccess + SecurityAudit (sts:AssumeRole ExternalId)",
                    """
                    AWSTemplateFormatVersion: '2010-09-09'
                    Parameters:
                      UACRFTrustedPrincipalArn:
                        Type: String
                    Resources:
                      UACRFReadOnlyRole:
                        Type: AWS::IAM::Role
                        Properties:
                          RoleName: UACRFReadOnlyCollector
                          AssumeRolePolicyDocument:
                            Version: '2012-10-17'
                            Statement:
                              - Effect: Allow
                                Principal: { AWS: !Ref UACRFTrustedPrincipalArn }
                                Action: sts:AssumeRole
                                Condition:
                                  StringEquals: { sts:ExternalId: "%s" }
                          ManagedPolicyArns:
                            - arn:aws:iam::aws:policy/job-function/ViewOnlyAccess
                            - arn:aws:iam::aws:policy/CloudWatchReadOnlyAccess""".formatted(extId),
                    "aws cloudformation deploy --stack-name uacrf-readonly --region " + region + " --capabilities CAPABILITY_NAMED_IAM --template-file uacrf-aws-readonly.yaml"
            );
        };
    }

    @Transactional
    public ConnectionVerificationResult verifyConnection(UUID tenantId, UUID environmentId, UUID connectionId) {
        long startNs = System.nanoTime();
        ConnectionDto conn = repository.findConnection(tenantId, environmentId, connectionId)
                .orElseThrow(() -> new DiscoveryDomainException(
                        HttpStatus.NOT_FOUND, "CONNECTION_NOT_FOUND", "Connector not found: " + connectionId));

        String provider = conn.provider() != null ? conn.provider().toUpperCase(Locale.ROOT) : "UNKNOWN";
        List<VerificationCheck> checks = new java.util.ArrayList<>();

        boolean readOnly = conn.accessLevel() == null
                || !(conn.accessLevel().toUpperCase(Locale.ROOT).contains("WRITE")
                || conn.accessLevel().toUpperCase(Locale.ROOT).contains("ADMIN"));
        checks.add(new VerificationCheck("Least-Privilege Read-Only Guard", readOnly,
                readOnly ? "Access level '" + conn.accessLevel() + "' has zero write/mutation scope."
                        : "Rejecting write/admin role on discovery connector per NFR-SEC-003."));

        boolean hasScope = (conn.externalAccountId() != null && !conn.externalAccountId().isBlank())
                || (conn.compartmentOrScope() != null && !conn.compartmentOrScope().isBlank())
                || "SAMPLE_LOCAL".equalsIgnoreCase(conn.telemetrySource());
        checks.add(new VerificationCheck("Account / Scope Identifier", hasScope,
                hasScope ? "Scoped to account/project '" + (conn.externalAccountId() != null ? conn.externalAccountId() : conn.compartmentOrScope()) + "'."
                        : "Missing externalAccountId or compartmentOrScope."));

        String roleRef = conn.roleArnOrProfile() != null ? conn.roleArnOrProfile().trim() : "";
        boolean roleValid = switch (provider) {
            case "AWS" -> roleRef.startsWith("arn:aws:iam::") || roleRef.startsWith("profile:");
            case "GCP" -> roleRef.contains("@") || roleRef.startsWith("projects/") || roleRef.contains("iam.gserviceaccount.com");
            case "AZURE" -> !roleRef.isBlank() || (conn.externalAccountId() != null && !conn.externalAccountId().isBlank());
            case "OCI" -> roleRef.startsWith("ocid1.") || !roleRef.isBlank();
            default -> true;
        };
        if ("SAMPLE_LOCAL".equalsIgnoreCase(conn.telemetrySource())) {
            roleValid = true;
        }
        checks.add(new VerificationCheck("Credential / Role Syntax (" + provider + ")", roleValid,
                roleValid ? "Validated credential binding format for " + provider + "."
                        : "Provide a valid " + provider + " role ARN / service account / OCID."));

        boolean extIdValid = !"AWS".equals(provider) || "SAMPLE_LOCAL".equalsIgnoreCase(conn.telemetrySource())
                || (conn.externalId() != null && !conn.externalId().isBlank());
        checks.add(new VerificationCheck("Confused-Deputy ExternalId", extIdValid,
                extIdValid ? "ExternalId bound (" + (conn.externalId() != null ? conn.externalId() : "N/A") + ")."
                        : "AWS cross-account connections require sts:ExternalId."));

        boolean allPassed = checks.stream().allMatch(VerificationCheck::passed);
        String nextStatus = allPassed ? "VERIFIED_READ_ONLY" : "NEEDS_CONFIG";
        String summary = allPassed
                ? "Verified read-only " + provider + " onboarding checks (safe for continuous or on-demand polling)."
                : "Configuration incomplete — review failed permission check(s).";

        Instant now = Instant.now();
        repository.updateConnectionVerification(tenantId, environmentId, connectionId, nextStatus, summary, now);
        long latencyMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
        return new ConnectionVerificationResult(connectionId, provider, nextStatus, allPassed, latencyMs, checks, summary, now);
    }

    public List<DiscoveredServiceCandidateDto> listServiceCandidates(
            UUID tenantId, UUID environmentId, boolean excludeRegistered) {
        java.util.Set<String> registeredIds = new java.util.HashSet<>();
        if (excludeRegistered && forwardDownstream) {
            try {
                List<?> rows = catalogClient.get()
                        .uri("/v1/services?tenantId=" + tenantId + "&environmentId=" + environmentId)
                        .retrieve()
                        .body(List.class);
                if (rows != null) {
                    for (Object obj : rows) {
                        if (obj instanceof Map<?, ?> row && row.get("canonicalId") != null) {
                            String cid = row.get("canonicalId").toString().trim().toLowerCase(Locale.ROOT);
                            registeredIds.add(cid);
                            if (cid.startsWith("service:")) {
                                registeredIds.add("urn:uacrf:svc:" + cid.substring("service:".length()));
                            }
                        }
                    }
                }
            } catch (Exception ignored) {
                // Fail-open on candidate discovery query when catalog is temporarily unreachable
            }
        }

        class Acc {
            final String canonicalId;
            final java.util.Set<String> providers = new java.util.LinkedHashSet<>();
            final java.util.Set<String> resourceIds = new java.util.LinkedHashSet<>();
            String bindingStatus = "UNCERTAIN";
            double confidence = 0.50;
            boolean ownerConfirmed = false;
            Instant lastObservedAt = Instant.EPOCH;

            Acc(String canonicalId) {
                this.canonicalId = canonicalId;
            }
        }

        Map<String, Acc> byService = new java.util.LinkedHashMap<>();
        for (DiscoveredEdgeDto edge : repository.listDiscoveredEdges(tenantId, environmentId)) {
            if ("SAMPLE_LOCAL".equalsIgnoreCase(edge.telemetrySource())
                    || !"Service".equalsIgnoreCase(edge.sourceLabel())
                    || edge.sourceCanonicalId() == null) {
                continue;
            }
            String cid = edge.sourceCanonicalId().trim().toLowerCase(Locale.ROOT);
            if (!cid.startsWith("urn:uacrf:svc:") || registeredIds.contains(cid)) {
                continue;
            }
            Acc acc = byService.computeIfAbsent(cid, Acc::new);
            String prov = inferProviderFromEdge(edge);
            if (prov != null) {
                acc.providers.add(prov);
            }
            if (edge.targetCanonicalId() != null && !"FailureDomain".equalsIgnoreCase(edge.targetLabel())) {
                acc.resourceIds.add(edge.targetCanonicalId());
            }
            if ("CONFIRMED".equalsIgnoreCase(edge.edgeState())) {
                acc.bindingStatus = "CONFIRMED";
                acc.confidence = Math.max(acc.confidence, 0.90);
            }
            if (edge.ownerConfirmed()) {
                acc.ownerConfirmed = true;
                acc.confidence = Math.max(acc.confidence, 1.0);
            }
            if (edge.lastObservedAt() != null && edge.lastObservedAt().isAfter(acc.lastObservedAt)) {
                acc.lastObservedAt = edge.lastObservedAt();
            }
        }

        for (ObservationDto obs : repository.listObservations(tenantId, environmentId)) {
            if ("SAMPLE_LOCAL".equalsIgnoreCase(obs.telemetrySource()) || obs.subjectCanonicalId() == null) {
                continue;
            }
            String cid = obs.subjectCanonicalId().trim().toLowerCase(Locale.ROOT);
            if (!cid.startsWith("urn:uacrf:svc:") || registeredIds.contains(cid)) {
                continue;
            }
            Acc acc = byService.computeIfAbsent(cid, Acc::new);
            if (obs.provider() != null && !obs.provider().isBlank()) {
                acc.providers.add(obs.provider().trim().toUpperCase(Locale.ROOT));
            }
            if (obs.rawReference() != null && !obs.rawReference().isBlank() && !obs.rawReference().startsWith("sample://")) {
                acc.resourceIds.add(obs.rawReference().trim());
            }
            Instant seen = obs.occurredAt() != null ? obs.occurredAt() : obs.ingestedAt();
            if (seen != null && seen.isAfter(acc.lastObservedAt)) {
                acc.lastObservedAt = seen;
            }
        }

        return byService.values().stream()
                .map(acc -> {
                    String slugName = acc.canonicalId.startsWith("urn:uacrf:svc:")
                            ? acc.canonicalId.substring("urn:uacrf:svc:".length())
                            : acc.canonicalId;
                    List<String> provs = acc.providers.isEmpty() ? List.of("CLOUD") : List.copyOf(acc.providers);
                    List<String> resources = List.copyOf(acc.resourceIds);
                    return new DiscoveredServiceCandidateDto(
                            acc.canonicalId,
                            slugName,
                            provs,
                            resources,
                            resources.size(),
                            acc.bindingStatus,
                            acc.confidence,
                            acc.ownerConfirmed,
                            acc.lastObservedAt.equals(Instant.EPOCH) ? null : acc.lastObservedAt
                    );
                })
                .sorted(java.util.Comparator.comparingDouble(DiscoveredServiceCandidateDto::confidence).reversed()
                        .thenComparing(java.util.Comparator.comparingInt(DiscoveredServiceCandidateDto::resourceCount).reversed())
                        .thenComparing(DiscoveredServiceCandidateDto::suggestedName))
                .toList();
    }

    private static String inferProviderFromEdge(DiscoveredEdgeDto edge) {
        if (edge.observationSource() != null) {
            String src = edge.observationSource().toUpperCase(Locale.ROOT);
            if (src.contains("AWS")) return "AWS";
            if (src.contains("GCP")) return "GCP";
            if (src.contains("AZURE")) return "AZURE";
            if (src.contains("OCI")) return "OCI";
            if (src.contains("OTEL")) return "OTEL";
        }
        if (edge.targetCanonicalId() != null) {
            String tgt = edge.targetCanonicalId().toLowerCase(Locale.ROOT);
            if (tgt.startsWith("urn:uacrf:cloud:aws:")) return "AWS";
            if (tgt.startsWith("urn:uacrf:cloud:gcp:")) return "GCP";
            if (tgt.startsWith("urn:uacrf:cloud:azure:")) return "AZURE";
            if (tgt.startsWith("urn:uacrf:cloud:oci:")) return "OCI";
        }
        return null;
    }
}
