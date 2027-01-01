# UACRF Implemented Solution Class Diagrams (`CD-01`–`CD-08`)

> **How to Read This Guide:** Each diagram shows the exact Java (`Java 25` / `Spring Boot 4.1.2`) and Python (`3.12` / `Keras 3` + `Ray 2.60`) building blocks implemented in the codebase—with a quick plain-English explanation before every chart so you always know **why** these classes work together before reading method names.

### Table of Contents
1. [`CD-01`: Shared Contracts, Cryptography & Transactional Outbox (`libs/*`)](#cd-01-shared-contracts-cryptography--transactional-outbox-libs)
2. [`CD-02`: Identity Authority & Service/Journey Catalog (`S01`, `S02`)](#cd-02-identity-authority--servicejourney-catalog-s01-s02)
3. [`CD-03`: 4-Cloud Discovery, Scrubbing, WORM Evidence & Sole Graph Writer (`S03`, `S04`, `S06`)](#cd-03-4-cloud-discovery-scrubbing-worm-evidence--sole-graph-writer-s03-s04-s06)
4. [`CD-04`: Objectives Rules, Safe Imports, Path Independence & Sealed Receipts (`S05`, `S07`, `P1`, `P5`)](#cd-04-objectives-rules-safe-imports-path-independence--sealed-receipts-s05-s07-p1-p5)
5. [`CD-05`: Policy Gates, Break-Glass, Temporal Recovery & 8-Layer Rollback (`S10`, `S11`, `P2`, `P3`, `P6`)](#cd-05-policy-gates-break-glass-temporal-recovery--8-layer-rollback-s10-s11-p2-p3-p6)
6. [`CD-06`: Knowledge, ML Governance, AI Advisory, Commercial Assurance & Edge/UI (`S08`–`UX01`)](#cd-06-knowledge-ml-governance-ai-advisory-commercial-assurance--edgeui-s08ux01)
7. [`CD-07`: Optional Python Keras 3 + Ray (`Data / Tune / Train / Serve`) Sidecar (`services/ml-trainer`)](#cd-07-optional-python-keras-3--ray-data--tune--train--serve-sidecar-servicesml-trainer)
8. [`CD-08`: Critical Sector Profiles, Closed-Loop Adaptation & 13-Framework Crosswalks (`S02`, `S08`, `S14`)](#cd-08-critical-sector-profiles-closed-loop-adaptation--13-framework-crosswalks-s02-s08-s14)

---

## `CD-01`: Shared Contracts, Cryptography & Transactional Outbox (`libs/*`)

**In plain English:** Before any Spring Modulith domain or trust-boundary pod sends an alert or approves an emergency fix, every module agrees on the exact data shapes (`uacrf-contracts`), digital locks and cloud request signers (`uacrf-crypto`), and database tenant fences + safe event queues (`uacrf-outbox`).

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    direction LR
    class Neo4jOntology {
        <<utility>>
        +requireNodeLabel(label: String)
        +requireRelationshipType(type: String)
        +validatePropertyKeys(props: Map)
    }
    class CanonicalEvidenceEvent {
        <<record>>
        +UUID eventId
        +String provider
        +String subjectCanonicalId
        +String rawDigest
    }
    class BoundedRecoveryAuthorization {
        <<record>>
        +String authorizationId
        +String actionType
        +List~String~ targetCanonicalIds
        +int maximumTargets
        +int maximumTrafficPercentage
        +String audience
        +String nonce
        +Instant expiresAt
    }
    class CanonicalJson {
        <<utility>>
        +canonicalizeBytes(value: Object) byte[]
        +sha256Hex(bytes: byte[]) String
        +digestObject(value: Object) String
    }
    class EnvelopeSigner {
        -RSAKey signingKey
        -Clock clock
        +sign(issuer, audience, subject, nonce, expiresAt, claims) String
        +verify(token, publicKey, expectedAudience) JWTClaimsSet
    }
    class FipsCryptoProfile {
        <<utility>>
        +int FIPS_MIN_RSA_KEY_BITS = 3072
        +generateKey(keyId, fipsMode) RSAKey
        +assertKeyCompliant(key, fipsMode)
    }
    class AwsSigV4SignerSupport {
        <<utility>>
        +resolveCredentials(...) AwsCredentials
        +signRequest(...) Map
    }
    class GcpOAuthAssertionSupport {
        <<utility>>
        +resolveCredentialsPath(...) Path
        +isUnsafeEgressHost(url) boolean
        +signServiceAccountAssertion(...) String
    }
    class OciRequestSignerSupport {
        <<utility>>
        +loadConfig(path, profile) OciConfig
        +signRequest(...) Map
    }
    class KmsKeyProvider {
        <<interface>>
        +providerName() String
        +fipsValidated() boolean
        +resolveSigningKey(keyId) RSAKey
    }
    class VaultOrCloudKmsProvider {
        -String providerName
        -boolean fipsMode
        +resolveSigningKey(keyId) RSAKey
    }
    class OutboxKafkaRelay {
        +relayPendingBatch(jdbc, producer, topic, limit) int
    }
    class TenantRlsSession {
        <<utility>>
        +bindTenant(jdbc, tenantId)
        +clear(jdbc)
    }

    KmsKeyProvider <|.. VaultOrCloudKmsProvider
    FipsCryptoProfile ..> KmsKeyProvider
    EnvelopeSigner ..> CanonicalJson
```

---

## `CD-02`: Identity Authority & Service/Journey Catalog (`S01`, `S02`)

**In plain English:** `S01` (`control-core` `identity`) ensures no single engineer can quietly give themselves keys or lock out all admins, while `S02` (`control-core` `catalog`) maps raw cloud resources into business services, multi-step customer journeys, AI agent workloads, and cross-cloud aliases.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    class IdentityController {
        +createPrincipal(request) PrincipalDto
        +submitGrantDecision(request) GrantDecisionDto
        +createMembership(request) MembershipDto
        +exchangeDelegationToken(request) DelegationTokenDto
    }
    class IdentityAuthorityService {
        -IdentityRepository repository
        -EnvelopeSigner signer
        +admitPrincipal(request) PrincipalDto
        +decideGrant(request) GrantDecisionDto
        +grantMembership(request) MembershipDto
        +exchangeDelegation(request) DelegationTokenDto
    }
    class IdentityRepository {
        -JdbcTemplate jdbc
        +insertPrincipal(...)
        +insertGrantDecision(...)
        +consumeGrantAndInsertMembership(...)
    }
    class CatalogController {
        +listServices(...)
        +listAgentWorkloads(...)
        +createCustomerJourney(...)
        +listJourneyRollups(...)
        +reorderSteps(...)
        +linkCapability(...)
        +listComputePlacements(...)
        +listProviderAliases(...)
    }
    class CatalogService {
        -CatalogRepository repository
        -MeteringRecorder meteringRecorder
        +registerService(...)
        +registerAgentWorkload(...)
        +listJourneyRollups(...)
        +activateAgentVersion(...)
        +submitAndReviewImpactProfile(...)
    }
    class ComputeAndAliasService {
        +registerPlacement(...)
        +registerProviderAlias(...)
        +listPlacements(...)
    }
    class CatalogRepository {
        -JdbcTemplate jdbc
        +insertService(...)
        +insertAgentWorkload(...)
        +insertCustomerJourney(...)
    }

    IdentityController --> IdentityAuthorityService
    IdentityAuthorityService --> IdentityRepository
    IdentityAuthorityService ..> EnvelopeSigner
    CatalogController --> CatalogService
    CatalogController --> ComputeAndAliasService
    CatalogService --> CatalogRepository
```

---

## `CD-03`: 4-Cloud Discovery, Scrubbing, WORM Evidence & Sole Graph Writer (`S03`, `S04`, `S06`)

**In plain English:** These three services gather cloud signals across `AWS`, `Azure`, `GCP`, `OCI`, and `OTel`, erase sensitive personal secrets (`PiiPhiScrubber`), reject fake/synthetic data and lock real proof in write-once storage (`QualificationEngine` + `ObjectLockWormClient`), and keep the Neo4j map honest against silent tampering (`GraphDriftReconciler`).

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    class TelemetryAdapter {
        <<interface>>
        +providerKey() String
        +telemetrySource() String
        +collectSnapshot(tenantId, envId, scenarioKey) AdapterBatch
    }
    class SampleLocalScenarioGenerator
    class MultiCloudTelemetryAdapters
    class PiiPhiScrubber {
        +scrubText(input) ScrubResult
        +scrubDimensions(dimensions) Map
    }
    class ContinuousTelemetryStreamService {
        +upsertPolicy(...)
        +runScheduledPollCycle()
    }
    class CorrelationWindowService {
        +correlateWindowBatch(...) CorrelationOutcome
        +getStats(...) CorrelationStatsDto
    }
    class DiscoveryIngestionService {
        -PiiPhiScrubber scrubber
        -CloudInventoryPollerGateway inventoryGateway
        -AwsRuntimeTelemetryPoller awsPoller
        -AzureRuntimeTelemetryPoller azurePoller
        -GcpRuntimeTelemetryPoller gcpPoller
        -OciRuntimeTelemetryPoller ociPoller
        +ingestObservation(req) ObservationDto
        +pollCloudInventory(req) InventoryNormalizationResult
        +loadSampleLocalScenario(req) SampleScenarioResult
    }
    class CloudInventoryPollerGateway {
        -AwsCredentialProvider awsCreds
        -AzureCredentialProvider azureCreds
        -GcpCredentialProvider gcpCreds
        -OciCredentialProvider ociCreds
        +pollAndNormalize(provider, scopeFilter) InventoryNormalizationResult
    }
    class EvidenceQualificationService {
        -QualificationEngine engine
        -ObjectLockWormClient wormClient
        +submitEvidence(pkgId, req) EvidencePackageDto
        +exportPackage(pkgId) ExportBundleDto
    }
    class QualificationEngine {
        +qualify(itemKey, sourceKind, detail, expectedRevision, ttl) QualificationVerdict
    }
    class ObjectLockWormClient {
        +storeWormObject(key, payloadJson, sha256Digest) boolean
        +verifyWormObject(key, expectedSha256) boolean
    }
    class KnowledgeGraphService {
        -Neo4jGraphGateway neo4jGateway
        -GraphDriftReconciler driftReconciler
        +projectEdges(req) ProjectionResult
        +queryBoundedNeighborhood(req) SubgraphDto
    }
    class Neo4jGraphGateway {
        +mergeNodeAndEdge(...)
        +readTopology(...)
    }
    class GraphDriftReconciler {
        +reconcile(tenantId, envId) DriftReport
    }

    TelemetryAdapter <|.. SampleLocalScenarioGenerator
    TelemetryAdapter <|.. MultiCloudTelemetryAdapters
    DiscoveryIngestionService --> TelemetryAdapter
    DiscoveryIngestionService --> PiiPhiScrubber
    DiscoveryIngestionService --> CloudInventoryPollerGateway
    ContinuousTelemetryStreamService --> DiscoveryIngestionService
    DiscoveryIngestionService --> CorrelationWindowService
    EvidenceQualificationService --> QualificationEngine
    EvidenceQualificationService --> ObjectLockWormClient
    KnowledgeGraphService --> Neo4jGraphGateway
    KnowledgeGraphService --> GraphDriftReconciler
```

---

## `CD-04`: Objectives Rules, Safe Imports, Path Independence & Sealed Receipts (`S05`, `S07`, `P1`, `P5`)

**In plain English:** `S05` turns live numbers into clear stoplights (`NORMAL`..`CRITICAL` or zero-assumption `UNKNOWN`) while staging conflicting objective imports safely, and `S07` proves backup routes don't share hidden failure axes before sealing every report with an unforgeable RS256 signature.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    class ObjectivesControlService {
        -CoreRuleEvaluator ruleEvaluator
        -EnvironmentScopeQuery envScopeQuery
        -EvidenceFreshnessQuery evidenceFreshnessQuery
        +createObjective(req) ObjectiveDto
        +evaluateRisk(req) RiskEvaluationDto
    }
    class CoreRuleEvaluator {
        +evaluate(req) EvaluationVerdict
    }
    class ObjectiveImportService {
        +previewImport(req) ImportPreviewDto
        +resolveConflict(conflictId, req) ObjectiveDto
    }
    class AssessmentEngineService {
        -PathIndependenceCertifier certifier
        -GraphTopologyQuery graphTopologyQuery
        -MeteringRecorder meteringRecorder
        -EnvelopeSigner signer
        +runAssessment(req) AssessmentDto
        +reviewAssessment(id, req) AssessmentDto
        +sealDecisionEnvelope(id) DecisionEnvelopeDto
        +replayEnvelope(req) ReplayResultDto
    }
    class PathIndependenceCertifier {
        +certify(primaryDomains, alternateDomains) PathCertificationOutcome
    }
    class GraphTopologyQuery {
        <<interface>>
        +inspectSharedControlPlanes(tenantId, envId, serviceCanonicalId) SharedPlaneInspection
    }

    ObjectivesControlService --> CoreRuleEvaluator
    ObjectivesControlService --> EnvironmentScopeQuery
    ObjectivesControlService --> EvidenceFreshnessQuery
    ObjectiveImportService --> ObjectivesControlService
    AssessmentEngineService --> PathIndependenceCertifier
    AssessmentEngineService --> GraphTopologyQuery
    AssessmentEngineService ..> EnvelopeSigner
```

---

## `CD-05`: Policy Gates, Break-Glass, Temporal Recovery & 8-Layer Rollback (`S10`, `S11`, `P2`, `P3`, `P6`)

**In plain English:** `S10` acts like a two-key launch panel checking OPA rules, topology deltas, and emergency break-glass limits before handing out a single-use key. `S11` executes recovery through crash-proof Temporal workflows and automatically undoes the action if *any* of the 8 validation layers fails.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    class PolicyAuthorityService {
        -PolicyEvaluator evaluator
        -MaterialGraphDeltaClassifier deltaClassifier
        -EnvelopeSigner signer
        +proposeRecovery(req) RecoveryProposalDto
        +approveProposal(id, req) RecoveryProposalDto
        +issueBoundedAuthorization(id, req) BoundedRecoveryAuthorization
        -slugSegment(raw, fallback) String
    }
    class PolicyEvaluator {
        +evaluateOpaOrLocal(input) PolicyOutcome
    }
    class MaterialGraphDeltaClassifier {
        +classify(baselineDigest, currentDigest, wideningDetected) DeltaVerdict
    }
    class BreakGlassService {
        +requestEmergencyBreakGlass(req) BreakGlassGrantDto
        +completePostIncidentReview(grantId, req) BreakGlassGrantDto
    }
    class RecoveryWorkflow {
        <<interface>>
        +executeBoundedRecovery(...) WorkflowOutcome
    }
    class RecoveryWorkflowImpl {
        -RecoveryActivities activities
        +executeBoundedRecovery(...) WorkflowOutcome
    }
    class RecoveryActivities {
        <<interface>>
        +executeBoundedAction(...) ActionResult
        +runCrossLayerValidation(...) ValidationResult
        +compensateBoundedAction(...) ActionResult
    }
    class RecoveryActivitiesImpl {
        -Map~String, ProviderActionAdapter~ adapters
        -CrossLayerValidator validator
    }
    class RecoveryOrchestrationService {
        -CrossLayerValidator validator
        -TemporalRecoveryRunner temporalRunner
        -Map~String, ProviderActionAdapter~ adapters
        +getKillSwitch(...) KillSwitchDto
        +setLiveExecutionPolicy(...) LiveExecutionPolicyDto
        +executeRecovery(req) RecoveryExecutionDto
    }
    class TemporalRecoveryRunner {
        +startWorker() void
        +executeWorkflow(req) WorkflowOutcome
    }
    class ProviderActionAdapter {
        <<interface>>
        +adapterKey() String
        +execute(...) AdapterOutcome
        +compensate(...) AdapterOutcome
    }
    class KubernetesLocalRollbackAdapter
    class CloudTrafficFailoverAdapter
    class CloudComputeScalingAdapter
    class AwsLiveRecoveryGateway
    class AzureLiveRecoveryGateway
    class GcpLiveRecoveryGateway
    class OciLiveRecoveryGateway
    class CrossLayerValidator {
        -RestClient discoveryClient
        -RestClient graphClient
        -RestClient objectivesClient
        -RestClient evidenceClient
        -RestClient policyClient
        -RestClient advisoryClient
        -RestClient probeClient
        -String syntheticProbeUrl
        +validateExecution(tenantId, envId, serviceCanonicalId, actionType, simulateProbeFailure, dryRunProposed) ValidationOutcome
    }

    PolicyAuthorityService --> PolicyEvaluator
    PolicyAuthorityService --> MaterialGraphDeltaClassifier
    PolicyAuthorityService ..> BoundedRecoveryAuthorization
    RecoveryWorkflow <|.. RecoveryWorkflowImpl
    RecoveryActivities <|.. RecoveryActivitiesImpl
    RecoveryWorkflowImpl --> RecoveryActivities
    RecoveryActivitiesImpl --> ProviderActionAdapter
    RecoveryActivitiesImpl --> CrossLayerValidator
    RecoveryOrchestrationService --> TemporalRecoveryRunner
    TemporalRecoveryRunner ..> RecoveryWorkflow
    RecoveryOrchestrationService --> ProviderActionAdapter
    RecoveryOrchestrationService --> CrossLayerValidator
    ProviderActionAdapter <|.. KubernetesLocalRollbackAdapter
    ProviderActionAdapter <|.. CloudTrafficFailoverAdapter
    ProviderActionAdapter <|.. CloudComputeScalingAdapter
    CloudTrafficFailoverAdapter --> AwsLiveRecoveryGateway
    CloudTrafficFailoverAdapter --> AzureLiveRecoveryGateway
    CloudTrafficFailoverAdapter --> GcpLiveRecoveryGateway
    CloudTrafficFailoverAdapter --> OciLiveRecoveryGateway
    CloudComputeScalingAdapter --> AwsLiveRecoveryGateway
    CloudComputeScalingAdapter --> AzureLiveRecoveryGateway
    CloudComputeScalingAdapter --> GcpLiveRecoveryGateway
    CloudComputeScalingAdapter --> OciLiveRecoveryGateway
```

---

## `CD-06`: Knowledge, ML Governance, AI Advisory, Commercial Assurance & Edge/UI (`S08`–`UX01`)

**In plain English:** Covers verified post-incident learning, ML Model Cards & dual-gated training orchestration, safe LLM advisory agents that never mute Critic dissent, commercial lifecycle/OSCAL/webhook reporting, and the locked-down Edge + Portal front door.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    class KnowledgeGovernanceService {
        +submitArticle(...)
        +closeLearningItem(id, req)
        +runExperiment(req)
    }
    class MlPromotionService {
        +registerModelCard(ownerId, req) ModelCardDto
        +promoteModel(id, approverId, stage) ModelCardDto
        +evaluateDriftAndAutoDemote(id, drift) ModelCardDto
    }
    class MlTrainingOrchestrationService {
        -MlPromotionService mlPromotionService
        +getTrainingPolicy(...) TrainingPolicyDto
        +updateTrainingPolicy(...) TrainingPolicyDto
        +triggerTrainingJob(...) TrainingJobDto
        +predictShadowViaRayServe(...) Map
    }
    class QuantitativeShadowEngine {
        +computeShadowState(...) QuantitativeSnapshot
        +runSection105Benchmark() PaperBenchmarkReport
    }
    class AdvisoryController {
        +runAdvisory(req) AdvisoryFindingDto
        +runCoordinatedPipeline(req) AdvisoryFindingDto
        +reviewFinding(id, req) List
        +listOrchestrationRuns(tenantId, envId) List
    }
    class AdvisoryAgentService {
        -DeterministicArbiter arbiter
        -EnterpriseLlmGateway llmGateway
        -AdvisoryContextGroundingService groundingService
        -OrchestrationRunService orchestrationService
        +runAdvisory(req) AdvisoryFindingDto
        +runCoordinatedPipeline(req) AdvisoryFindingDto
        +reviewFinding(id, req) List
    }
    class AdvisoryContextGroundingService {
        +gather(tenantId, envId, contextRef, queryPrompt) GroundedContextSummaryDto
        +formatPromptAppendix(summary) String
    }
    class DeterministicArbiter {
        +arbitrate(proposals) ArbitratedOutcome
    }
    class GcpVertexCredentialResolver {
        +resolveAccessToken(...) String
    }
    class EnterpriseLlmGateway {
        -GcpVertexCredentialResolver vertexResolver
        +scrubOutboundPrompt(prompt) String
        +synthesize(queryPrompt, contextRef) SynthesisOutcome
        +synthesizeWithContext(queryPrompt, contextRef, grounding) SynthesisOutcome
        +synthesizeRole(roleName, queryPrompt, grounding) SynthesisOutcome
    }
    class OrchestrationRunService {
        +admitRun(req) OrchestrationRunDto
        +recordStepCheckpoint(runId, req) OrchestrationRunDto
        +completeRun(runId, summary) OrchestrationRunDto
    }
    class ComplianceAssuranceService {
        +getComplianceCrosswalk(framework) List
        +createAssuranceRoom(req) CreatedAssuranceRoomResponse
    }
    class MeteringRecorder {
        <<interface>>
        +record(tenantId, envId, dimension, provider, qty, unit) void
    }
    class ReportingModuleConfig {
        +meteringRecorder(service) MeteringRecorder
    }
    class OutboxPublisherScheduler {
        +relayPendingOutboxes() void
        +pollAuditConsumer() void
    }
    class PortalApiController {
        -UacrfEdgeClient edge
        +buildOverview(...) Map
        +buildControl(...) Map
        -computeJourneyHealthRows(...) List
    }
    class OperatingLandscapeMap {
        <<UI Component>>
        +renderStatusPills(sectorProfile, policyStatus, learningItems, adaptations)
        +renderInspector(selectedNode)
    }
    class AgentGoldenRegressionTests {
        <<CI Gate US-04-05>>
        +goldenLlmCorpusSuite() void
        +emitGoldenLlmReportJson() void
    }
    class CommercialFinOpsService {
        +recordMetering(...)
        +verifyBillingOutageIsolation() Map
    }
    class CommercialBillingService {
        -Map~String, PlanDefinition~ PLAN_CATALOG
        -Map~String, PlanDefinition~ effectiveCatalog
        +applyCatalogOverrides(catalogOverridesJson) void
        +listPlans() List~PlanDefinition~
        +getSubscription(tenantId, envId) SubscriptionDto
        +upsertSubscription(req) SubscriptionDto
        +createCheckoutSession(req) Map
        +handleStripeWebhook(payload, sigHeader) Map
    }
    class EcosystemIntegrationService {
        +listIntegrations(tenantId, envId) List
        +upsertIntegration(req) Map
        +manageChaosFreeze(req) Map
    }
    class CommercialLifecycleService {
        +advanceStage(...)
        +exportErpCsv(...)
        +generateOscalSsp() Map
    }
    class WebhookSubscriptionService {
        +listSubscriptions(tenantId, envId) List~WebhookSubscriptionDto~
        +subscribe(req) WebhookSubscriptionDto
        +toggleSubscription(webhookId, tenantId, envId, enabled) WebhookSubscriptionDto
        +sendTestEvent(webhookId, tenantId, envId) WebhookDeliveryDto
    }
    class WebhookDeliveryDispatcher {
        +dispatchSignedCloudEvent(...)
    }
    class EdgeSecurityConfig
    class EdgeProxyController {
        +forwardInProcess(...)
        +flushSandboxEnvironment(...)
    }
    class PortalController {
        -UacrfEdgeClient edge
    }

    MlTrainingOrchestrationService --> MlPromotionService
    MlTrainingOrchestrationService ..> FastApiSidecarApp : HTTP POST /v1/train & /v1/predict (CD-07)
    AgentGoldenRegressionTests ..> AdvisoryAgentService : Verifies Golden Corpus -> golden-llm-report.json
    AgentGoldenRegressionTests ..> DeterministicArbiter : Enforces Dissent Invariance
    AdvisoryController --> AdvisoryAgentService
    AdvisoryController --> OrchestrationRunService
    AdvisoryAgentService --> DeterministicArbiter
    AdvisoryAgentService --> EnterpriseLlmGateway
    EnterpriseLlmGateway --> GcpVertexCredentialResolver
    AdvisoryAgentService --> AdvisoryContextGroundingService
    AdvisoryAgentService --> OrchestrationRunService
    PortalController --> UacrfEdgeClient
    PortalApiController --> UacrfEdgeClient
    PortalApiController ..> OperatingLandscapeMap : Supplies sectorProfile/policyStatus/learning/adaptations
    UacrfEdgeClient --> EdgeProxyController : In-Process forwardInProcess (edge-gateway :8080)
    EdgeSecurityConfig ..> EdgeProxyController : @Order(1) /v1/** JWT + @Order(2) Portal OIDC PKCE
    EdgeProxyController ..> KnowledgeGovernanceService : HTTP -> control-core (:8082)
    EdgeProxyController ..> MlTrainingOrchestrationService : HTTP -> control-core (:8082)
    EdgeProxyController ..> QuantitativeShadowEngine : HTTP -> control-core (:8082)
    EdgeProxyController ..> AdvisoryAgentService : HTTP -> advisory-service (:8092)
    EdgeProxyController ..> OrchestrationRunService : HTTP -> advisory-service (:8092)
    EdgeProxyController ..> ComplianceAssuranceService : HTTP -> control-core (:8082)
    EdgeProxyController ..> CommercialFinOpsService : HTTP -> control-core (:8082)
    EdgeProxyController ..> CommercialBillingService : HTTP -> control-core (:8082)
    EdgeProxyController ..> CommercialLifecycleService : HTTP -> control-core (:8082)
    EdgeProxyController ..> EcosystemIntegrationService : HTTP -> control-core (:8082)
```

---

## `CD-07`: Optional Python Keras 3 + Ray (`Data / Tune / Train / Serve`) Sidecar (`services/ml-trainer`)

**In plain English:** When opted into (`UACRF_ML_TRAINING_ENABLED=true` + `--profile ml-training`), this separate Python container prepares telemetry batches with **Ray Data**, searches best model settings with **Ray Tune**, trains **Keras 3** models with **Ray Train**, and serves live non-authoritative shadow scores with **Ray Serve**.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    class FastApiSidecarApp {
        +health() Map
        +train_model(TrainJobRequest) TrainJobResponse
        +deploy_model(ServeDeployRequest) Map
        +predict_shadow(ShadowPredictRequest) Map
    }
    class TrainerSettings {
        +boolean enabled
        +String keras_backend
        +String ray_address
        +int default_num_workers
        +int max_workers
        +String artifact_dir
        +boolean require_live_dataset
        +String dataset_base_uri
        +String telemetry_db_url
        +String telemetry_sql_table
        +from_env() TrainerSettings
        +validate_dataset_ref(dataset_ref) void
    }
    class FeaturesAndMetrics {
        +Tuple FEATURE_COLUMNS
        +load_telemetry_windows(...) Map
        +_load_parquet_windows(uri_or_path) Map
        +_load_sql_windows(dsn, table, tenant, env) Map
        +prepare_telemetry_windows(...) Map
        +compute_empirical_metrics(...) Map
        +dataset_sha256(...) String
    }
    class KerasRayPipeline {
        +_build_ray_data_splits(...) Tuple
        +_run_ray_tune_hpo(...) Tuple
        +run_distributed_keras_ray_training(...) TrainingResult
    }
    class ResilienceShadowPredictorDeployment {
        +String model_name
        +String model_version
        +String keras_backend
        +predict_shadow(features: Map) Map
    }

    FastApiSidecarApp --> TrainerSettings
    FastApiSidecarApp --> KerasRayPipeline
    FastApiSidecarApp --> ResilienceShadowPredictorDeployment
    KerasRayPipeline --> FeaturesAndMetrics
    KerasRayPipeline --> ResilienceShadowPredictorDeployment
```

---

## `CD-08`: Critical Sector Profiles, Closed-Loop Adaptation & 13-Framework Crosswalks (`S02`, `S08`, `S14`)

**In plain English:** `SectorProfileService` binds each customer tenant to one of the 6 sector profiles (`Levels 0–4` autonomy ceiling + dual approval, including `GENERAL_ENTERPRISE`), `AdaptationLifecycleService` requires two-person sign-off before policy/runbook/drill improvements close the loop, and `ComplianceAssuranceService` maps technical enforcement across all 13 standards.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
classDiagram
    class SectorProfileService {
        +listTemplates() List~SectorTemplateDto~
        +getTenantProfile(tenantId, envId) TenantSectorProfileDto
        +upsertTenantProfile(actorId, req) TenantSectorProfileDto
    }
    class AdaptationLifecycleService {
        +listProposals(tenantId, envId) List~AdaptationProposalDto~
        +proposeAdaptation(proposerId, req) AdaptationProposalDto
        +decideAdaptation(proposalId, reviewerId, req) AdaptationProposalDto
    }
    class ComplianceAssuranceService {
        -List~ComplianceControlMapping~ CROSSWALK
        +getComplianceCrosswalk(framework) List~ComplianceControlMapping~
        +createAssuranceRoom(req) CreatedAssuranceRoomResponse
        +accessAssuranceBundle(roomId, token) AssuranceEvidenceBundleDto
    }
    class CatalogController {
        +listSectorTemplates() List~SectorTemplateDto~
        +getTenantSectorProfile(tenantId, envId) TenantSectorProfileDto
        +upsertTenantSectorProfile(actorId, req) TenantSectorProfileDto
    }
    class KnowledgeController {
        +listAdaptations(tenantId, envId) List~AdaptationProposalDto~
        +proposeAdaptation(proposerId, req) AdaptationProposalDto
        +decideAdaptation(proposalId, reviewerId, req) AdaptationProposalDto
    }
    CatalogController --> SectorProfileService
    KnowledgeController --> AdaptationLifecycleService
```
