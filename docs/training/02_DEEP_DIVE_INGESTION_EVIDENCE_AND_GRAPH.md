# Module 2 — Deep Dive: Identity, Discovery, Evidence & Graph (`S01`–`S06`)

> **What Happens Here:** Before UACRF decides whether a customer journey is healthy, it must answer four questions with mathematical certainty: **Who is asking?** (`S01`), **What do we care about?** (`S02`), **What is actually running right now?** (`S03`), **Is that telemetry genuine?** (`S04`), and **How is everything connected?** (`S06`).

---

## 1. End-to-End Flow at a Glance

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    Auth["S01 Identity\nTwo-Person Grants & 30s Delegation JWT"] -.-> Cat
    Cat["S02 Catalog\nServices, Journeys, AI Workloads & Cloud Aliases"] --> Disc["S03 Discovery\nPoll 4 Clouds & Scrub PII/PHI"]
    Disc -->|"Correlated telemetry batch"| Ev["S04 Evidence\nNo-Synthetic-Fallback & WORM Lock"]
    Ev -->|"VERIFIED batches only"| Graph["S06 Graph\nSole Neo4j Writer (58 Nodes / 55 Edges)\n& Drift Reconciler"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Auth,Disc coreStyle;
    class Cat advisoryStyle;
    class Ev,Graph storageStyle;
```

---

## 2. Step 1 — Zero-Trust Identity & Short-Lived Delegation (`S01`)

**Code:** `services/identity-service` (`:8082`) · **Schema:** `foundation.*`

### The Plain-English Idea
Suppose an engineer tries to promote themselves to full `ORG_ADMIN`, or deletes the only remaining administrator account. In a naive system, that takes one API click and breaks governance.

`IdentityAuthorityService` blocks both mistakes automatically:
1. **Two-Person Grant Rule:** Sensitive privilege grants saved in `foundation.grant_decision` require a second distinct approver before becoming active.
2. **Last-Admin Guard:** Attempting to remove the sole active administrator (`foundation.membership`) fails safely rather than stranding a tenant.
3. **30-Second Delegation JWTs (`/v1/delegations/exchange`):** When `edge-gateway` or an upstream orchestrator calls downstream services on behalf of a user, `S01` mints a **30-second RS256 delegation JWT** verifiable via `/.well-known/jwks.json`. Wait 31 seconds? The token expires automatically. Notice too that `edge-gateway` hides `/v1/delegations/exchange` from public callers!

---

## 3. Step 2 — Registering Services, Journeys & AI Agents (`S02`)

**Code:** `services/catalog-service` (`:8083`) · **Schema:** `catalog.*`

Cloud providers see raw resource IDs like `arn:aws:ecs:...` or `projects/demo/instances/...`. Business leaders care about **Customer Journeys** (like *"Checkout & Payment"* or *"AI Claims Review"*).

`S02` bridges both worlds cleanly:
- **Services & Capabilities (`catalog.service`, `catalog.capability_asset`, `catalog.shared_resource`):** Core software units and shared dependencies.
- **Customer Journeys (`catalog.customer_journey`, `catalog.journey_step`, `catalog.journey_impact_profile`):** Ordered multi-step flows (`steps:reorder`) tagged with business/financial/regulatory impact dimensions.
- **Protected AI Agent Workloads (`catalog.agent_workload_profile`, `catalog.agent_workload_version`):** Tracks versioned AI agents running in production so they receive the same resilience protection and kill-switch boundaries as classic databases.
- **Compute Placements & Multi-Cloud Aliases (`ComputeAndAliasService`):** Maps each canonical asset to concrete **compute placements** (`GCP`, `AWS`, `Azure`, `OCI`, `K8S`) and **provider resource aliases** (`catalog.provider_resource_alias`), making cross-cloud deduplication automatic.

---

## 4. Step 3 — Seeing Across 4 Clouds Safely (`S03`)

**Code:** `services/discovery-service` (`:8084`) · **Schema:** `discovery.*`

### How `discovery-service` Avoids Common Monitoring Traps

1. **Lightweight Native Signers (No SDK Bloat):**
   Using `AwsSigV4SignerSupport`, `GcpOAuthAssertionSupport`, and `OciRequestSignerSupport` from `uacrf-crypto`, `{Aws,Azure,Gcp,Oci}CredentialProvider` + `CloudInventoryPollerGateway` inspect **all `20` cloud resource families** across AWS, Azure, GCP, and OCI.

2. **Continuous Stream Policies (`ContinuousTelemetryStreamService`):**
   Operators configure continuous polling rules (`/v1/telemetry/stream-policy*`) alongside on-demand polls (`/v1/telemetry/poll/{gcp,aws,azure,oci}`).

3. **PII / PHI Scrubbing *Before* Disk (`PiiPhiScrubber`):**
   Cloud audit logs sometimes contain user emails, IP/session tokens, or medical hints. `PiiPhiScrubber` masks sensitive fields right at ingestion so raw secrets never land in PostgreSQL (`discovery.telemetry_observation`) or travel upstream to AI models.

4. **Correlation Windows (`CorrelationWindowService`):**
   Events landing within matching time windows are stitched together (`/v1/telemetry/correlate-batch`) to discover live runtime edges (`discovery.discovered_edge`)—revealing dependencies engineers forgot existed!

5. **Safe Local Testing (`SampleLocalScenarioGenerator`):**
   Generates realistic multi-layer incidents offline (`/v1/telemetry/sample-scenario`) when no live cloud credentials are wired.

---

## 5. Step 4 — Qualification & WORM Evidence Locking (`S04`)

**Code:** `services/evidence-service` (`:8085`) · **Schema:** `evidence.*`

Once telemetry arrives at `/v1/evidence/telemetry-batch`, `QualificationEngine` enforces **Patent 4 (No-Synthetic-Fallback)**:

| Check | Outcome if Broken | Why It Matters |
|---|---|---|
| Synthetic or unverified origin | **`REJECTED`** | Keeps synthetic test traffic from poisoning real risk scores |
| Expired timestamp / missing lineage | **`PROVISIONAL`** | Prevents stale snapshots from turning a red light green |
| Valid provenance + fresh + bound | **`VERIFIED`** | Promoted into `evidence.evidence_package` and downstream graph/rules |

Important extra guarantees in `S04`:
- **AI Dependency Lineage (`/v1/evidence/ai-dependencies`):** Records exact AI model providers, prompt/runtime dependencies, and tool calls into `evidence.ai_dependency_evidence`.
- **Write-Once-Read-Many Locking (`ObjectLockWormClient`):** Evidence packages persist hashes in `evidence.object_blob` backed by S3 Object Lock (`uacrf-evidence` in local MinIO/LocalStack or cloud WORM buckets in prod) and can be integrity-checked anytime via `/v1/evidence/blobs/verify`.

---

## 6. Step 5 — One Honest Graph Writer & Drift Detection (`S06`)

**Code:** `services/graph-service` (`:8086`) · **Schema:** `graph.*` · **Neo4j `5.26`**

### Why Only `graph-service` Touches Neo4j
If four different services ran random Cypher `MERGE` statements directly against Neo4j, nobody could say when a dependency appeared, who verified it, or whether it violates naming standards.

In UACRF, `Neo4jGraphGateway` is the **sole writer** to Neo4j:
1. Every node label and relationship passes through **`Neo4jOntology`** (`58` allowed `NodeLabel`s, `55` allowed `RelationshipType`s).
2. `Neo4jOntology.validatePropertyKeys(...)` blocks any accidental PII attributes from entering Neo4j properties.
3. Every reconciliation stamps an immutable ascending **`graphRevision`** in `graph.graph_revision` along with PostgreSQL projections (`graph.projected_node`, `graph.projected_edge`).

### How `GraphDriftReconciler` Spots Tampering
Suppose someone logs directly into the Neo4j browser (`:7474`) and deletes an inconvenient edge or creates a fake node behind UACRF's back.  
`GraphDriftReconciler` continuously compares what PostgreSQL expects (`PROJECTED`) against live Neo4j state—and immediately flags mismatches as **`DRIFTED`**, ensuring downstream assessments and policy decisions refuse to trust corrupted topology.

---

### Practice Walkthrough: Trace a Compromised Metric
1. An engineer runs an unapproved script feeding synthetic `99.99%` success telemetry into `S03`.
2. `S04`'s `QualificationEngine` spots the synthetic marker -> stamps it **`REJECTED`** (does *not* mark `VERIFIED`).
3. `S06` refuses to promote unverified edges; `S05` sees zero fresh `VERIFIED` telemetry -> returns **`RiskState = UNKNOWN`** (`GOV-TEL-001`) instead of letting the synthetic metric trick the dashboard green!
