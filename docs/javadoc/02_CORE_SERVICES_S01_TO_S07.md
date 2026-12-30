# Part 2 — Core Control Plane Services (`S01` to `S07`)

> **Plain-English Summary:** These seven services form UACRF's **eyes, memory, map, and scoreboard**. First we verify *who* can act (`S01`) and *what* you run (`S02`). Then we watch your clouds (`S03`), lock authentic evidence (`S04`), keep an honest topology map (`S06`), compute current risk (`S05`), and seal tamper-proof fault assessments (`S07`).

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    S01["S01 identity\n(control-core :8082)"] -.->|"delegates / scopes"| S02
    S02["S02 catalog\n(control-core :8082) Services, Journeys & AI"] --> S03["S03 discovery-service\n(:8084) 4-Cloud Polling & PII Scrub"]
    S03 -->|"raw telemetry batch"| S04["S04 evidence\n(control-core :8082) No-Synthetic-Fallback & WORM"]
    S04 -->|"VERIFIED batches"| S06["S06 graph\n(control-core :8082) Neo4j 5.26 & Drift Check"]
    S06 -->|"graphRevision"| S05["S05 objectives\n(control-core :8082) Rules & RiskState"]
    S06 -->|"paths"| S07["S07 assessment\n(control-core :8082) P5 Certs & P1 Sealed Envelopes"]
    S05 --> S07

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class S01,S02,S03,S05,S07 coreStyle;
    class S04,S06 storageStyle;
```

---

## 1. `S01` — `identity` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`identity` module) · **Package:** `io.uacrf.core.identity`  
**Core Concept:** *Zero-trust identity, separation of duties, and short-lived authority.*  
In regulated operations, nobody should approve their own high-risk permission change, and you should never accidentally delete the last administrator and lock your company out. Also, downstream trust-boundary pods (`discovery`, `recovery`, `advisory`) need a fast, verifiable way to know which human or agent initiated a request without sharing master secrets.

### Key Classes
| Class | Responsibility |
|---|---|
| `IdentityController` | REST API under `/.well-known/jwks.json`, `/v1/tenants/{tenantId}/environments`, `/v1/principals`, `/v1/owner-candidates`, `/v1/grants/decisions`, `/v1/memberships`, `/v1/delegations/exchange` |
| `IdentityAuthorityService` | Enforces two-person grant approvals, prevents removing the last `ORG_ADMIN` / `PLATFORM_ADMIN`, resolves deterministic owner candidates (`owner`, `steward`, `backup`), and mints **30-second RS256 delegation JWTs** signed by the service's published JWK key |
| `IdentityRepository` | JDBC repository storing principals, grants, memberships, idempotency keys, and immutable audit logs |

### Flyway Database Schema (`foundation.*`)
- `V1__init_identity.sql`: `foundation.tenant`, `foundation.environment`, `foundation.principal`, `foundation.grant_decision`, `foundation.membership`, `foundation.idempotency_record`, `foundation.audit_event`, `integration.outbox_event`
- `V2__enable_rls.sql` + `V5__enable_foundation_rls.sql`: `FORCE ROW LEVEL SECURITY` on tenant-scoped identity tables
- `V3__seed_bootstrap_owner_grants.sql` + `V4__self_serve_signup_and_invites.sql`: bootstrap owner grants, self-serve signup, and one-time workspace invites

---

## 2. `S02` — `catalog` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`catalog` module) · **Package:** `io.uacrf.core.catalog`  
**Core Concept:** *Inventory with business context.*  
Monitoring a lone virtual machine tells you CPU is 90%, not whether that VM keeps **Checkout** or a **Medical AI Triage Agent** alive. `S02` registers business services, multi-step Customer Journeys (with ordered steps and revenue/safety impact profiles), AI Agent Workload Profiles (including autonomy bounds and zero-assumption safety policies), shared infrastructure, and where compute lives across `GCP`, `AWS`, `Azure`, `OCI`, and `Kubernetes`.

### Key Classes
| Class | Responsibility |
|---|---|
| `CatalogController` | Exposes `/v1/services`, `/v1/agent-workloads`, `/v1/customer-journeys` (including `steps:reorder`, `impact-profile`, and `/v1/customer-journeys/rollups`), `/v1/sectors/{templates,profile}`, `/v1/shared-resources`, `/v1/compute-placements`, `/v1/provider-aliases` |
| `CatalogService` | Manages CRUD, journey step ordering, shared capability assets, agent workload versions, and catalog audit trails |
| `ComputeAndAliasService` | Maps internal canonical assets to provider-specific IDs (ARNs, GCP selfLinks, Azure ARM IDs, OCI OCIDs) so multi-cloud discovery correlates resources cleanly |

### Flyway Database Schema (`catalog.*`)
- `V1__init_catalog.sql`: `catalog.service`, `catalog.agent_workload_profile`, `catalog.agent_workload_version`, `catalog.customer_journey`, `catalog.journey_step`, `catalog.journey_capability`, `catalog.journey_impact_profile`, `catalog.journey_impact_dimension`, `catalog.shared_resource`, `catalog.capability_asset`, `catalog.idempotency_record`, `catalog.audit_event`, `integration.outbox_event`
- `V2__enable_rls.sql` + `V3__compute_placement_and_aliases.sql` + `V4__sector_resilience_profiles.sql`: enforces RLS and adds `catalog.compute_placement`, `catalog.provider_resource_alias`, and the `6` pre-configured `catalog.sector_template` / `catalog.tenant_sector_profile` bindings

---

## 3. `S03` — `discovery-service` (`:8084`)

**Module:** [`services/discovery-service`](../../services/discovery-service) · **Package:** `io.uacrf.discovery`  
**Core Concept:** *Safe multi-cloud sight without storing secrets or personal data.*  
`discovery-service` gathers topology and live metrics across AWS, Azure, GCP, OCI, and OpenTelemetry (`OTel`), scrubs personal information *before* saving anything, links correlated signals across cloud layers, and optionally runs continuous polling policies.

### Architecture Highlights
- **PII / PHI Hygiene (`PiiPhiScrubber`)**: Redacts sensitive fields (emails, tokens, health/personal attributes) in telemetry before persistence or forwarding.
- **20 Resource Families Across 4 Clouds (`CloudInventoryPollerGateway`)**: Queries real control-plane inventory (e.g., AWS Resource Explorer 2 / CloudWatch, GCP Cloud Asset / Monitoring / Logging, Azure Resource Graph / Entra / Monitor, OCI Resource Search / Audit Events) using native signers from `uacrf-crypto` and dedicated `AwsCredentialProvider`, `AzureCredentialProvider`, `GcpCredentialProvider`, and `OciCredentialProvider`.
- **Runtime Telemetry & Continuous Streaming**: `{Aws,Azure,Gcp,Oci}RuntimeTelemetryPoller` + `ContinuousTelemetryStreamService` manage configurable polling intervals and streaming policies.
- **Cross-Layer Correlation (`CorrelationWindowService`)**: Groups raw events arriving within time windows so `discovery-service` can infer real runtime edges (`DISCOVERED_EDGE`) across compute, database, queue, and network layers.
- **Local Testing & Adapter SPI**: `TelemetryAdapter` SPI, `MultiCloudTelemetryAdapters`, and `SampleLocalScenarioGenerator` allow deterministic offline scenarios without needing live hyperscaler accounts.

### REST Routes & Flyway Schema (`discovery.*`)
- **Routes (`DiscoveryController`):** `/v1/connections`, `/v1/telemetry/events`, `/v1/discovery/edges`, `/v1/telemetry/sample-scenario`, `/v1/inventory/*`, `/v1/telemetry/poll/{gcp,aws,azure,oci}`, `/v1/telemetry/stream-policy*`, `/v1/telemetry/correlate-batch`, `/v1/telemetry/correlation-stats`
- **Tables (`V1`–`V4`, RLS & Outbox):** `discovery.connector_connection`, `discovery.collection_run`, `discovery.telemetry_observation`, `discovery.discovered_edge`, `discovery.telemetry_stream_policy`

---

## 4. `S04` — `evidence` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`evidence` module) · **Package:** `io.uacrf.core.evidence`  
**Core Concept:** *No synthetic fallback and write-once tamper protection (Patent 4).*  
If telemetry looks fake, stale, unsigned, or disconnected from any real asset in the graph, it is **dangerous** to pretend everything is fine. The `evidence` module stamps every incoming batch as `VERIFIED`, `PROVISIONAL`, or `REJECTED`, captures AI agent dependency proof (models, prompts, MCP/tool calls), and locks immutable evidence blobs into WORM storage.

### Key Classes
| Class | Responsibility |
|---|---|
| `EvidenceController` | REST API under `/v1/evidence/packages*`, `/v1/evidence/telemetry-batch`, `/v1/evidence/ai-dependencies`, `/v1/evidence/blobs/verify` |
| `QualificationEngine` | Implements **Patent 4 No-Synthetic-Fallback**: checks source provenance, timestamp freshness, canonical ID binding, and synthetic flags (`REJECTED` if forged/synthetic, `PROVISIONAL` if stale, `VERIFIED` if clean) |
| `EvidenceQualificationService` | Coordinates evidence packaging, AI dependency evidence recording, and integrity verification |
| `ObjectLockWormClient` | Multi-cloud immutable storage abstraction targeting AWS S3 Object Lock (`COMPLIANCE`/`GOVERNANCE`), GCP Bucket Lock, Azure Immutable Blob, OCI Object Retention, and local MinIO WORM |

### Flyway Database Schema (`evidence.*`)
- `V1__init_evidence.sql` + `V2__enable_rls.sql`: `evidence.evidence_package`, `evidence.evidence_item`, `evidence.ai_dependency_evidence`, `evidence.object_blob`, `integration.outbox_event` (+ `FORCE ROW LEVEL SECURITY`)

---

## 5. `S06` — `graph` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`:8082`, `graph` module) · **Package:** `io.uacrf.core.graph`  
**Core Concept:** *One authorized mapmaker, plus a silent tamper alarm.*  
If multiple modules wrote directly into Neo4j, nobody could trust which dependencies were authentic. `control-core`'s `graph` module (`Neo4jGraphGateway`) is the **sole writer** to Neo4j `5.26`, keeps PostgreSQL projection tables in sync with each versioned `graphRevision`, and runs continuous drift reconciliation to spot unapproved edits (`DRIFTED` vs `PROJECTED`).

### Key Classes
| Class | Responsibility |
|---|---|
| `GraphController` | Routes under `/v1/graph/{reconcile,revisions/current,dependencies,ai-lineage,project-edges,edges/{edgeId}/confirm}` |
| `Neo4jGraphGateway` | Sole Neo4j writer; validates every label, relationship, and property map through `Neo4jOntology` before touching Cypher |
| `GraphDriftReconciler` | Compares PostgreSQL-projected graph revisions against Neo4j state, flagging unauthorized out-of-band mutations as `DRIFTED` |
| `KnowledgeGraphService` | Reconciles `VERIFIED` evidence and discovered edges into monotonically numbered `graphRevision` snapshots, serves downstream blast-radius queries, and projects AI dependency lineage |

### Flyway Database Schema (`graph.*`)
- `V1__init_graph.sql` + `V2__enable_rls.sql`: `graph.graph_revision`, `graph.projected_node`, `graph.projected_edge`, `integration.outbox_event` (+ `FORCE ROW LEVEL SECURITY`)

---

## 6. `S05` — `objectives` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`objectives` module) · **Package:** `io.uacrf.core.objectives`  
**Core Concept:** *Deterministic, transparent stoplights—never guesses when blind.*  
When telemetry arrives, `CoreRuleEvaluator` applies deterministic multi-layer rules (Appendix I) rather than black-box AI guesses. If critical telemetry is missing or stale, it immediately returns `UNKNOWN` (`GOV-TEL-001`).

### Inside `CoreRuleEvaluator` (Observed Exact Rules)
Source: [`CoreRuleEvaluator.java`](../../services/control-core/src/main/java/io/uacrf/core/objectives/service/CoreRuleEvaluator.java)

| Rule Code | Layer | Trigger Condition | Resulting `RiskState` |
|---|---|---|---|
| `GOV-TEL-001` | Governance | `telemetryStale == true` or `orderSuccessRatePct == null` | **`UNKNOWN`** (fails closed immediately) |
| `SEC-AUTH-001` | Security | `securityAlertActive == true` | **`CRITICAL`** |
| `APP-ERR-002` / `001` / `APP-SLO-003` | Application | Order success `< 75.0%` (`CRITICAL`), `< 95.0%` (`ELEVATED`), `< 99.5%` (`GUARDED`) | `CRITICAL` / `ELEVATED` / `GUARDED` |
| `INF-SAT-001` / `INF-CMP-001` / `INF-STR-001` | Infrastructure | CPU `> 85%`, autoscaling headroom `< 15%`, storage IOPS `> 80%` | `ELEVATED` |
| `INF-NET-001` | Infrastructure | Network packet loss `> 1.0%` | **`CRITICAL`** |
| `PLT-QUE-001` | Platform | Async queue DLQ backlog `> 50` messages | `ELEVATED` |
| `DAT-DB-001` | Data | Database connection pool exhaustion `> 90.0%` | **`CRITICAL`** |
| `AI-SAF-001` | AI / Data | Protected AI dependency subgroup safety or feature drift flagged | `ELEVATED` |

### Other Key Classes & Schema (`objectives.*`)
- `ObjectivesController` (`/v1/objectives`, `/v1/control/{evaluations,evaluate,evaluate-telemetry}`, `/v1/objectives/{import-conflicts,import-preview,import-resolve/{conflictId}}`)
- `ObjectiveImportService` — Handles **AB.3 non-destructive import preview & conflict staging** so external SLO/RTO/RPO imports never silently overwrite manual human targets.
- `ObjectivesControlService` — Persists SLO/RTO/RPO targets and risk evaluations.
- Tables: `objectives.service_objective`, `objectives.risk_evaluation`, `objectives.import_conflict` (+ RLS & Outbox)

---

## 7. `S07` — `assessment` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`assessment` module) · **Package:** `io.uacrf.core.assessment`  
**Core Concept:** *True fault-domain independence and court-ready decision receipts (Patents 1 & 5).*  
Having "two backup servers" is useless if both share the exact same **region, availability zone, cluster, KMS encryption key, DNS provider, Identity Provider, or third-party AI vendor**.  
`S07` certifies real path independence across **9 shared-fate dimensions** (`PathIndependenceCertifier`) and seals every assessment into a cryptographically signed receipt that can be independently replayed later (`AssessmentEngineService`).

### Key Classes
| Class | Responsibility |
|---|---|
| `AssessmentController` | Routes under `/v1/assessments*`, `/v1/path-certifications`, `/v1/decision-replays` |
| `PathIndependenceCertifier` | **Patent 5:** Inspects primary vs. fallback paths across `REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, and `VENDOR` to detect hidden single points of failure |
| `AssessmentEngineService` | Runs resilience assessments, seals outputs using **Patent 1** (`CanonicalJson` RFC 8785 + SHA-256 + `EnvelopeSigner` RS256 JWS), and replays historic `DecisionEnvelope` snapshots deterministically (`VERIFIED` vs `TAMPER_DETECTED`) |

### Flyway Database Schema (`assessment.*`)
- `V1__init_assessment.sql` + `V2__enable_rls.sql`: `assessment.resilience_assessment`, `assessment.assessment_finding`, `assessment.path_certification`, `assessment.decision_envelope`, `integration.outbox_event` (+ `FORCE ROW LEVEL SECURITY`)
