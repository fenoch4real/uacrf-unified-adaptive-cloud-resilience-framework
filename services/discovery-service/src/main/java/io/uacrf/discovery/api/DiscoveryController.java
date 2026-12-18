package io.uacrf.discovery.api;

import com.fasterxml.jackson.databind.JsonNode;
import io.uacrf.discovery.api.DiscoveryDtos.*;
import io.uacrf.discovery.service.ContinuousTelemetryStreamService;
import io.uacrf.discovery.service.CorrelationWindowService;
import io.uacrf.discovery.service.DiscoveryIngestionService;
import io.uacrf.discovery.service.ObservabilityAndIncidentService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class DiscoveryController {

    private final DiscoveryIngestionService service;
    private final ContinuousTelemetryStreamService streamService;
    private final CorrelationWindowService correlationService;
    private final ObservabilityAndIncidentService observabilityService;

    public DiscoveryController(DiscoveryIngestionService service,
                               ContinuousTelemetryStreamService streamService,
                               CorrelationWindowService correlationService,
                               ObservabilityAndIncidentService observabilityService) {
        this.service = service;
        this.streamService = streamService;
        this.correlationService = correlationService;
        this.observabilityService = observabilityService;
    }

    @GetMapping("/connections")
    public List<ConnectionDto> listConnections(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listConnections(tenantId, environmentId);
    }

    @PostMapping("/connections")
    @ResponseStatus(HttpStatus.CREATED)
    public ConnectionDto createConnection(@Valid @RequestBody CreateConnectionRequest request) {
        return service.createConnection(request);
    }

    @GetMapping("/connections/onboarding-pack")
    public OnboardingIacPack onboardingPack(
            @RequestParam(defaultValue = "AWS") String provider,
            @RequestParam UUID tenantId,
            @RequestParam(required = false) String externalAccountId,
            @RequestParam(required = false) String regions) {
        return service.generateOnboardingPack(provider, tenantId, externalAccountId, regions);
    }

    @PostMapping("/connections/{connectionId}/verify")
    public ConnectionVerificationResult verifyConnection(
            @PathVariable UUID connectionId,
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId) {
        return service.verifyConnection(tenantId, environmentId, connectionId);
    }

    @PostMapping("/telemetry/events")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ObservationDto ingestTelemetry(@Valid @RequestBody TelemetryIngestRequest request) {
        return service.ingestObservation(request);
    }

    @GetMapping("/telemetry/events")
    public List<ObservationDto> listTelemetry(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listObservations(tenantId, environmentId);
    }

    @GetMapping("/discovery/edges")
    public List<DiscoveredEdgeDto> listDiscoveredEdges(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return service.listDiscoveredEdges(tenantId, environmentId);
    }

    @GetMapping("/discovery/service-candidates")
    public List<DiscoveredServiceCandidateDto> listServiceCandidates(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam(defaultValue = "true") boolean excludeRegistered) {
        return service.listServiceCandidates(tenantId, environmentId, excludeRegistered);
    }

    @PostMapping("/telemetry/sample-scenario")
    @ResponseStatus(HttpStatus.CREATED)
    public SampleScenarioResult loadSampleScenario(@Valid @RequestBody SampleScenarioRequest request) {
        return service.loadSampleLocalScenario(request);
    }

    @GetMapping("/telemetry/adapters")
    public List<java.util.Map<String, String>> listAdapters() {
        return service.listRegisteredAdapters();
    }

    @GetMapping("/inventory/profiles")
    public List<CloudInventoryProfile> listInventoryProfiles() {
        return service.listInventoryProfiles();
    }

    @GetMapping("/inventory/resource-families")
    public List<ResourceFamilyDescriptor> listResourceFamilies() {
        return service.listResourceFamilies();
    }

    @PostMapping("/inventory/normalize")
    public InventoryNormalizationResult normalizeInventory(@Valid @RequestBody InventoryNormalizeRequest request) {
        return service.normalizeInventory(request);
    }

    @PostMapping("/inventory/poll")
    public InventoryNormalizationResult pollInventory(@Valid @RequestBody InventoryPollRequest request) {
        return service.pollCloudInventory(request);
    }

    @PostMapping("/telemetry/poll/gcp")
    public RuntimeTelemetryPollResult pollGcpRuntimeTelemetry(@Valid @RequestBody GcpRuntimeTelemetryPollRequest request) {
        return service.pollGcpRuntimeTelemetry(request);
    }

    @PostMapping("/telemetry/poll/aws")
    public AwsRuntimeTelemetryPollResult pollAwsRuntimeTelemetry(@Valid @RequestBody AwsRuntimeTelemetryPollRequest request) {
        return service.pollAwsRuntimeTelemetry(request);
    }

    @PostMapping("/telemetry/poll/azure")
    public AzureRuntimeTelemetryPollResult pollAzureRuntimeTelemetry(@Valid @RequestBody AzureRuntimeTelemetryPollRequest request) {
        return service.pollAzureRuntimeTelemetry(request);
    }

    @PostMapping("/telemetry/poll/oci")
    public OciRuntimeTelemetryPollResult pollOciRuntimeTelemetry(@Valid @RequestBody OciRuntimeTelemetryPollRequest request) {
        return service.pollOciRuntimeTelemetry(request);
    }

    @GetMapping("/telemetry/stream-policy")
    public TelemetryStreamPolicyDto getStreamPolicy(@RequestParam UUID tenantId, @RequestParam UUID environmentId) {
        return streamService.getPolicy(tenantId, environmentId);
    }

    @PostMapping("/telemetry/stream-policy")
    public TelemetryStreamPolicyDto updateStreamPolicy(@Valid @RequestBody UpdateTelemetryStreamPolicyRequest request) {
        return streamService.updatePolicy(request);
    }

    @PostMapping("/telemetry/stream-policy/tick")
    public ContinuousStreamTickResult triggerStreamTick(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestParam(defaultValue = "false") boolean force) {
        return streamService.triggerCycle(tenantId, environmentId, force);
    }

    @PostMapping("/telemetry/correlate-batch")
    public CorrelationWindowService.CorrelatedBatchResult correlateBatch(
            @RequestParam UUID tenantId,
            @RequestParam UUID environmentId,
            @RequestBody List<CorrelationWindowService.RawSignalEvent> events) {
        return correlationService.correlateAndDeduplicate(tenantId, environmentId, events);
    }

    @GetMapping("/telemetry/correlation-stats")
    public Map<String, Object> correlationStats() {
        return correlationService.stats();
    }

    @PostMapping({"/telemetry/otel", "/telemetry/otel/**"})
    @ResponseStatus(HttpStatus.ACCEPTED)
    public OtelBatchIngestResult ingestOtelTelemetry(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) UUID environmentId,
            @RequestHeader(value = "X-UACRF-Tenant-Id", required = false) UUID headerTenantId,
            @RequestHeader(value = "X-UACRF-Environment-Id", required = false) UUID headerEnvironmentId,
            @RequestParam(defaultValue = "false") boolean force,
            @RequestBody(required = false) JsonNode payload) {
        UUID resolvedTenant = tenantId != null ? tenantId : headerTenantId;
        UUID resolvedEnv = environmentId != null ? environmentId : headerEnvironmentId;
        return streamService.ingestOtelJson(resolvedTenant, resolvedEnv, force, payload);
    }

    @PostMapping("/telemetry/import/prometheus")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ObservabilityAndIncidentService.ObservabilityIngestResult importPrometheusSli(
            @RequestBody ObservabilityAndIncidentService.PrometheusSliImportRequest request) {
        return observabilityService.importPrometheusSli(request);
    }

    @PostMapping("/telemetry/import/datadog")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ObservabilityAndIncidentService.ObservabilityIngestResult importDatadogSli(
            @RequestBody ObservabilityAndIncidentService.DatadogSliImportRequest request) {
        return observabilityService.importDatadogSli(request);
    }

    @PostMapping("/telemetry/webhooks/pagerduty")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ObservabilityAndIncidentService.ObservabilityIngestResult ingestPagerDutyWebhook(
            @RequestBody ObservabilityAndIncidentService.PagerDutyWebhookRequest request) {
        return observabilityService.ingestPagerDutyWebhook(request);
    }

    @PostMapping("/telemetry/webhooks/traversal")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ObservabilityAndIncidentService.ObservabilityIngestResult ingestTraversalWebhook(
            @RequestBody ObservabilityAndIncidentService.TraversalAiSreWebhookRequest request) {
        return observabilityService.ingestTraversalWebhook(request);
    }
}
