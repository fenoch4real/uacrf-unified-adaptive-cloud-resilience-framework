package io.uacrf.discovery.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class DiscoveryDtos {

    private DiscoveryDtos() {
    }

    public record ConnectionDto(
            UUID connectionId,
            UUID tenantId,
            UUID environmentId,
            String connectionName,
            String provider,
            String status,
            String accessLevel,
            String telemetrySource,
            String affectedSource,
            String impactNote,
            String recoveryAccess,
            Instant lastCollectedAt,
            String externalAccountId,
            String compartmentOrScope,
            String roleArnOrProfile,
            String externalId,
            String regions,
            boolean continuousEnabled
    ) {
        public ConnectionDto(
                UUID connectionId, UUID tenantId, UUID environmentId, String connectionName,
                String provider, String status, String accessLevel, String telemetrySource,
                String affectedSource, String impactNote, String recoveryAccess, Instant lastCollectedAt) {
            this(connectionId, tenantId, environmentId, connectionName, provider, status, accessLevel,
                    telemetrySource, affectedSource, impactNote, recoveryAccess, lastCollectedAt,
                    null, null, null, null, "", true);
        }
    }

    public record CreateConnectionRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String connectionName,
            @NotBlank String provider,
            @NotBlank String accessLevel,
            String telemetrySource,
            String affectedSource,
            String impactNote,
            String externalAccountId,
            String compartmentOrScope,
            String roleArnOrProfile,
            String externalId,
            String regions,
            Boolean continuousEnabled
    ) {
        public CreateConnectionRequest(
                UUID tenantId, UUID environmentId, String connectionName, String provider,
                String accessLevel, String telemetrySource, String affectedSource, String impactNote) {
            this(tenantId, environmentId, connectionName, provider, accessLevel, telemetrySource,
                    affectedSource, impactNote, null, null, null, null, "", true);
        }
    }

    public record TelemetryIngestRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            UUID serviceId,
            @NotBlank String subjectCanonicalId,
            @NotBlank String provider,
            @NotBlank String signalType,
            @NotBlank String metricName,
            Double value,
            String unit,
            Double threshold,
            @NotBlank String severity,
            String telemetrySource,
            Map<String, String> dimensions
    ) {
    }

    public record ObservationDto(
            UUID observationId,
            UUID tenantId,
            UUID environmentId,
            UUID serviceId,
            String subjectCanonicalId,
            String provider,
            String signalType,
            String metricName,
            Double metricValue,
            String unit,
            Double thresholdValue,
            String severity,
            String telemetrySource,
            String rawDigest,
            String rawReference,
            Instant occurredAt,
            Instant ingestedAt
    ) {
    }

    public record DiscoveredEdgeDto(
            UUID edgeId,
            UUID tenantId,
            UUID environmentId,
            String sourceCanonicalId,
            String sourceLabel,
            String sourceDisplay,
            String relationshipType,
            String targetCanonicalId,
            String targetLabel,
            String targetDisplay,
            String importance,
            String edgeState,
            String observationSource,
            boolean ownerConfirmed,
            String telemetrySource,
            Instant lastObservedAt
    ) {
    }

    public record SampleScenarioRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            String scenarioKey
    ) {
    }

    public record SampleScenarioResult(
            String scenarioKey,
            String telemetrySource,
            String provenanceClass,
            int observationsCreated,
            int edgesDiscovered,
            List<ObservationDto> observations,
            List<DiscoveredEdgeDto> edges,
            String note
    ) {
    }

    public record CloudInventoryProfile(
            String provider,
            boolean enabled,
            String authMode,
            String endpointUrl,
            String sourceName,
            Map<String, String> scopeMetadata
    ) {
    }

    public record ResourceFamilyDescriptor(
            String ruleFamily,
            String domainName,
            String canonicalNodeLabel,
            String awsServices,
            String azureServices,
            String gcpServices,
            String ociServices
    ) {
    }

    public record RawCloudAssetRecord(
            @NotBlank String resourceId,
            @NotBlank String nativeType,
            String displayName,
            String serviceCanonicalId,
            String region,
            String availabilityZone,
            String failureDomain,
            String runtimeKind,
            Integer minCapacity,
            Integer maxCapacity,
            Integer currentCapacity,
            Map<String, String> tags
    ) {
    }

    public record InventoryNormalizeRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String provider,
            String telemetrySource,
            boolean persist,
            @NotNull List<RawCloudAssetRecord> assets
    ) {
    }

    public record InventoryPollRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            @NotBlank String provider,
            String scopeFilter,
            UUID connectionId,
            String region,
            String externalAccountId,
            String roleArnOrProfile,
            String externalId
    ) {
        public InventoryPollRequest(UUID tenantId, UUID environmentId, String provider, String scopeFilter) {
            this(tenantId, environmentId, provider, scopeFilter, null, null, null, null, null);
        }
    }

    public record CloudScopeOverride(
            String externalAccountId,
            String compartmentOrScope,
            String roleArnOrProfile,
            String externalId,
            String region
    ) {
    }

    public record NormalizedComputePlacementDto(
            String serviceCanonicalId,
            String cloudProvider,
            String runtimeKind,
            String region,
            String availabilityZone,
            String failureDomain,
            String clusterOrPool,
            int minCapacity,
            int maxCapacity,
            int currentCapacity,
            boolean autoscalingEnabled
    ) {
    }

    public record NormalizedAliasDto(
            String serviceCanonicalId,
            String cloudProvider,
            String providerResourceId,
            double confidence,
            String sourceSystem,
            Instant observedAt
    ) {
    }

    public record InventoryNormalizationResult(
            String provider,
            String telemetrySource,
            int assetsNormalized,
            List<ObservationDto> observations,
            List<DiscoveredEdgeDto> edges,
            List<NormalizedComputePlacementDto> computePlacements,
            List<NormalizedAliasDto> aliases
    ) {
    }

    public record GcpRuntimeTelemetryPollRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            String projectId,
            String metricFilter,
            Boolean includeMetrics,
            Boolean includeLogs,
            Integer windowMinutes,
            boolean persist
    ) {
    }

    public record RuntimeTelemetryPollResult(
            String provider,
            String projectId,
            String telemetrySource,
            int metricsCount,
            int logsCount,
            List<ObservationDto> observations,
            String note
    ) {
    }

    public record AwsRuntimeTelemetryPollRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            String region,
            String logGroupName,
            Boolean includeMetrics,
            Boolean includeLogs,
            Integer windowMinutes,
            boolean persist,
            String roleArn,
            String externalId
    ) {
        public AwsRuntimeTelemetryPollRequest(
                UUID tenantId, UUID environmentId, String region, String logGroupName,
                Boolean includeMetrics, Boolean includeLogs, Integer windowMinutes, boolean persist) {
            this(tenantId, environmentId, region, logGroupName, includeMetrics, includeLogs, windowMinutes, persist, null, null);
        }
    }

    public record AwsRuntimeTelemetryPollResult(
            String provider,
            String region,
            String telemetrySource,
            int metricsCount,
            int logsCount,
            List<ObservationDto> observations,
            String note
    ) {
    }

    public record AzureRuntimeTelemetryPollRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            String subscriptionId,
            String resourceId,
            Boolean includeMetrics,
            Boolean includeLogs,
            Integer windowMinutes,
            boolean persist
    ) {
    }

    public record AzureRuntimeTelemetryPollResult(
            String provider,
            String subscriptionId,
            String telemetrySource,
            int metricsCount,
            int logsCount,
            List<ObservationDto> observations,
            String note
    ) {
    }

    public record OciRuntimeTelemetryPollRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            String region,
            String compartmentOcid,
            Boolean includeMetrics,
            Boolean includeLogs,
            Integer windowMinutes,
            boolean persist,
            String profile,
            String tenancyOcid
    ) {
        public OciRuntimeTelemetryPollRequest(
                UUID tenantId, UUID environmentId, String region, String compartmentOcid,
                Boolean includeMetrics, Boolean includeLogs, Integer windowMinutes, boolean persist) {
            this(tenantId, environmentId, region, compartmentOcid, includeMetrics, includeLogs, windowMinutes, persist, null, null);
        }
    }

    public record OciRuntimeTelemetryPollResult(
            String provider,
            String region,
            String compartmentOcid,
            String telemetrySource,
            int metricsCount,
            int logsCount,
            List<ObservationDto> observations,
            String note
    ) {
    }

    public record TelemetryStreamPolicyDto(
            UUID tenantId,
            UUID environmentId,
            String streamMode,
            boolean continuousEnabled,
            boolean otelIngestEnabled,
            int pollIntervalSeconds,
            String enabledProviders,
            String reason,
            String updatedBy,
            Instant lastStreamRunAt,
            String lastStreamStatus,
            String lastStreamSummary,
            Instant updatedAt
    ) {
    }

    public record UpdateTelemetryStreamPolicyRequest(
            @NotNull UUID tenantId,
            @NotNull UUID environmentId,
            boolean continuousEnabled,
            Boolean otelIngestEnabled,
            Integer pollIntervalSeconds,
            String enabledProviders,
            String reason,
            String updatedBy
    ) {
    }

    public record ContinuousStreamTickResult(
            UUID tenantId,
            UUID environmentId,
            String streamMode,
            boolean executed,
            int providersPolled,
            int assetsNormalized,
            int observationsIngested,
            int edgesDiscovered,
            String summary,
            Instant executedAt
    ) {
    }

    public record OtelBatchIngestResult(
            String streamMode,
            boolean accepted,
            int observationsIngested,
            int edgesDiscovered,
            String note
    ) {
    }

    public record OnboardingIacPack(
            String provider,
            String format,
            String templateTitle,
            String externalId,
            String requiredReadOnlyRole,
            String snippet,
            String quickstartCommand
    ) {
    }

    public record VerificationCheck(
            String checkName,
            boolean passed,
            String detail
    ) {
    }

    public record ConnectionVerificationResult(
            UUID connectionId,
            String provider,
            String status,
            boolean verified,
            long latencyMs,
            List<VerificationCheck> checks,
            String summary,
            Instant verifiedAt
    ) {
    }

    public record DiscoveredServiceCandidateDto(
            String canonicalId,
            String suggestedName,
            List<String> providers,
            List<String> resourceIds,
            int resourceCount,
            String bindingStatus,
            double confidence,
            boolean ownerConfirmed,
            Instant lastObservedAt
    ) {
    }
}
