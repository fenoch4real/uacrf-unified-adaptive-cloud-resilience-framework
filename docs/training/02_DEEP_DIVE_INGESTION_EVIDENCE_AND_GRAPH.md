# Module 2 — Deep Dive: Identity, Discovery, Sectors, Evidence & Graph (`S01`–`S06`)

> **Navigation:** [Syllabus](README.md) · [<- Module 1: Foundations](01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md) · **Module 2: Ingestion, Evidence & Graph** · [Next -> Module 3: Rules, Policy & Recovery](03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md)
>
> **Level:** `Level 2A — Operator & Platform Ingestion` · **Time:** `45 minutes` · **Prerequisites:** [Module 1](01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md)

> **What Happens Here:** Before UACRF decides whether a customer journey is healthy, it must answer five questions with mathematical certainty: **Who is asking?** (`S01`), **What business journeys & industry rules matter?** (`S02`), **What is actually running across all clouds right now?** (`S03`), **Is that telemetry genuine?** (`S04`), and **How is everything connected?** (`S06`).

---

## 1. End-to-End Flow at a Glance

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    Auth["S01 Identity\nTwo-Person Grants & 30s Delegation JWT"] -.-> Cat
    Cat["S02 Catalog & Sectors\nServices, Journeys, AI Workloads & 6 Sector Ceilings"] --> Disc["S03 Discovery\nPoll 4 Clouds & Scrub PII/PHI"]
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

**Code:** `services/control-core` (`identity` module, `:8082`) · **Schema:** `foundation.*` · **UI:** `/settings/access`

### Plain-English Idea
Suppose an engineer tries to promote themselves to full `ORG_ADMIN`, or deletes the only remaining administrator account. In a naive system, that takes one API click and breaks governance.

`IdentityAuthorityService` blocks both mistakes automatically:
1. **Two-Person Grant Rule:** Sensitive privilege grants saved in `foundation.grant_decision` require a second distinct approver before becoming active.
2. **Last-Admin Guard:** Attempting to remove the sole active administrator (`foundation.membership`) fails safely rather than stranding a tenant.
3. **30-Second Delegation JWTs (`/v1/delegations/exchange`):** When `edge-gateway` or an upstream orchestrator calls downstream services on behalf of a user, `S01` mints a **30-second RS256 delegation JWT** verifiable via `/.well-known/jwks.json`. Wait 31 seconds? The token expires automatically. Notice too that `edge-gateway` blocks external callers from invoking `/v1/delegations/exchange` directly!
4. **Strict Environment Isolation & Clean Bootstrap (`/v1/tenants/{tenantId}/environments`):** Every tenant maintains independent environments in `foundation.environment` (`DEV`/`STAGING`/`PREPROD` `production=false` vs `PRODUCTION`/`REGULATED` `production=true`). Creating a new clean environment starts with `0` catalog services/journeys/telemetry while cloning active `HUMAN` principals + `owner.eligible` grants so operators can govern it immediately. Non-production sandboxes can also be flushed (`POST /v1/environments/{environmentId}:flush` when `uacrf.sandbox.flush-enabled=true`) without touching `PRODUCTION` or immutable `evidence.object_blob` / `recovery.consumed_nonce` ledgers.

---

## 3. Step 2 — Registering Services, Journeys, AI Workloads & Critical Sectors (`S02`)

**Code:** `services/control-core` (`catalog` module, `:8082`) · **Schema:** `catalog.*` · **UI:** `/services`, `/journeys`, `/agents`, `/compute`, `/resources`

Cloud providers see raw machine IDs like `arn:aws:ecs:...` or `projects/demo/instances/...`. Business leaders care about **Customer Journeys** (like *"Checkout & Payment"* or *"AI Claims Review"*).

`S02` bridges both worlds cleanly:
- **Services & Capabilities (`catalog.service`, `catalog.capability_asset`, `catalog.shared_resource`):** Core software units and shared dependencies (`UI`: `/services`, `/resources`).
- **Customer Journeys (`catalog.customer_journey`, `catalog.journey_step`, `catalog.journey_impact_profile`):** Ordered multi-step flows (`steps:reorder`) tagged with business/financial/regulatory impact dimensions (`UI`: `/journeys`).
- **Protected AI Agent Workloads (`catalog.agent_workload_profile`, `catalog.agent_workload_version`):** Tracks versioned AI agents running in production so they receive the same resilience protection and kill-switch boundaries as classic databases (`UI`: `/agents`).
- **Compute Placements & Multi-Cloud Aliases (`ComputeAndAliasService`):** Maps each canonical asset to concrete **compute placements** (`GCP`, `AWS`, `Azure`, `OCI`, `K8S`) and **provider resource aliases** (`catalog.provider_resource_alias`), making cross-cloud deduplication automatic (`UI`: `/compute`).

### First-Class 6-Sector Resilience Profiles (`SectorProfileService`)
An online gaming site does not share the same risk tolerance as a **hospital clinical system** or an **electrical grid operator**. `SectorProfileService` (`V4__sector_resilience_profiles.sql`) assigns every tenant environment to a sector template that sets concrete **governed autonomy ceilings (`0..4`)** and **mandatory two-person approval**—with **zero subjective numeric weights**:

| Sector Code | Critical Outcome | Max Autonomy | Dual Approval | Regulatory Baseline Frameworks |
|---|---|---|---|---|
| **`FINANCIAL_SERVICES`** | Transaction integrity & continuous settlement access | `3` | `TRUE` | `SOC 2`, `EU DORA`, `PCI DSS v4.0`, `UK PRA / FCA / NYDFS`, `ISO 27001` |
| **`HEALTHCARE`** | Patient safety & clinical data continuity / PHI safety | `2` | `TRUE` | `HIPAA`, `ISO 42001`, `ISO 27001`, `NIST AI RMF / EU AI Act`, `SOC 2` |
| **`GOVERNMENT`** | Continuity, sovereignty & trusted citizen services | `2` | `TRUE` | `FedRAMP`, `NIST SSDF / SLSA`, `ISO 27001`, `ISO 22301`, `SOC 2` |
| **`TELECOMMUNICATIONS`** | Low-latency connectivity & regional availability | `3` | `TRUE` | `EU NIS2 / NERC CIP`, `ISO 27001`, `ISO 22301`, `SOC 2` |
| **`ENERGY_INDUSTRIAL`** | Safe cyber-physical support & IT/OT boundary isolation | `2` | `TRUE` | `EU NIS2 / NERC CIP`, `ISO 27001`, `ISO 22301`, `NIST SSDF / SLSA` |
| **`GENERAL_ENTERPRISE`** *(Default)* | General multi-cloud business continuity | `3` | `TRUE` | `SOC 2`, `ISO 27001`, `GDPR / CCPA`, `ISO 42001` |

---

## 4. Step 3 — Seeing Across 4 Clouds Safely (`S03`)

**Code:** `services/discovery-service` (`:8084`) · **Schema:** `discovery.*` · **UI:** `/settings/connections`

### How `discovery-service` Avoids Common Monitoring Traps

1. **Read-Only Multi-Cloud Signers (`NFR-SEC-003` — Zero Write Permissions):**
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

**Code:** `services/control-core` (`evidence` module, `:8082`) · **Schema:** `evidence.*` · **UI:** `/evidence`, `/ai-dependencies`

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

**Code:** `services/control-core` (`:8082`, `graph` module) · **Schema:** `graph.*` · **Neo4j `5.26`** · **UI:** `/dependencies`

### Why Only `S06` (`control-core` `graph` module) Touches Neo4j
If four different services ran random Cypher `MERGE` statements directly against Neo4j, nobody could say when a dependency appeared, who verified it, or whether it violates naming standards.

In UACRF, `Neo4jGraphGateway` is the **sole writer** to Neo4j:
1. Every node label and relationship passes through **`Neo4jOntology`** (`58` allowed `NodeLabel`s, `55` allowed `RelationshipType`s).
2. `Neo4jOntology.validatePropertyKeys(...)` blocks any accidental PII attributes from entering Neo4j properties.
3. Every reconciliation stamps an immutable ascending **`graphRevision`** in `graph.graph_revision` along with PostgreSQL projections (`graph.projected_node`, `graph.projected_edge`).

### How `GraphDriftReconciler` Spots Tampering
Suppose someone logs directly into the Neo4j browser (`:7474`) and deletes an inconvenient edge or creates a fake node behind UACRF's back.  
`GraphDriftReconciler` continuously compares what PostgreSQL expects (`PROJECTED`) against live Neo4j state—and immediately flags mismatches as **`DRIFTED`**, ensuring downstream assessments and policy decisions refuse to trust corrupted topology.

---

## 7. Hands-On Walkthrough: Trace a Compromised Metric & Inspect Live UI

### Part A — Conceptual Trace
1. An engineer runs an unapproved script feeding synthetic `99.99%` success telemetry into `S03`.
2. `S04`'s `QualificationEngine` spots the synthetic marker -> stamps it **`REJECTED`** (does *not* mark `VERIFIED`).
3. `S06` refuses to promote unverified edges; `S05` sees zero fresh `VERIFIED` telemetry -> returns **`RiskState = UNKNOWN`** (`GOV-TEL-001`) instead of letting the synthetic metric trick the dashboard green!

### Part B — Real-World Onboarding & Live UI Walkthrough (`http://127.0.0.1:8080`)
1. **Apply Read-Only Credentials & Normalized IaC Tags (`/setup` & `/settings/connections`):**
   - In `/setup`, create an isolated tenant/environment and bind your sector template (`max_autonomy_level` + dual approval), then open **`/settings/connections`**.
   - Deploy the **1-Click Read-Only Cloud Onboarding IaC Pack** (`AWS`, `GCP`, `AZURE`, `OCI`, or `OTEL`), standardize `uacrf_service`, `uacrf_workload_kind` (`CONVENTIONAL` | `AGENT`), and `uacrf_ai_fallback` tags across Terraform/Kubernetes repos (`0.90 CONFIRMED` grouping vs `0.50 UNCERTAIN` untagged), and click **Verify** (`VERIFIED_READ_ONLY`) followed by **Poll Live Cloud**.
2. **Promote Discovered Cloud Services & AI Agents (`/services#promotion-inbox` & `/agents`):**
   - Live polling populates Neo4j topology (`/dependencies`) and compute placements (`/compute`) immediately, while unregistered discovered services appear in **`/services` -> `Discovered in Cloud — Promotion Inbox`** (`SAMPLE_LOCAL` fixtures excluded).
   - Assign **Domain**, **Criticality**, and **Human Owner**, then click **Promote** to bind confirmed aliases (`1.0 CONFIRMED`) and register autonomous AI workloads (`/agents`) + deterministic fallback proofs (`/ai-dependencies`).
3. **Run the 60-Minute Journey & Two-Person BIA Workshop (`/journeys`):**
   - Bring **Product/SRE** and **Finance/Risk** together once in Week 1–2: open **`/journeys`** -> create or open a critical journey (such as *Checkout*) -> order **Steps**, attach **Participating Services & AI Agents** (`REQUIRED` vs `OPTIONAL`), and author + independently approve the **Business Impact Profile** (`USD_PER_HOUR`, `TRANSACTIONS_PER_MIN`, or `PATIENTS_AFFECTED` — enforced via `403 SELF_REVIEW_PROHIBITED`).
4. **Verify Graph & Qualified Evidence (`/dependencies`, `/evidence`, `/ai-dependencies`):**
   - Open **`/dependencies`** to inspect upstream/downstream services, `AIModel` nodes (`USES_MODEL`), and shared `KMS`/`IdP`/`DNS` traps projected by `S06`.
   - Open **`/evidence`** and **`/ai-dependencies`** to see WORM-locked telemetry verification (`VERIFIED` vs `PROVISIONAL` vs `REJECTED`) and qualified AI deterministic fallback evidence.

---

## 8. Module 2 Self-Check Quiz

1. **Q1:** Why does `S01` (`control-core` `identity` module) mint internal **30-second delegation JWTs**, and why does `edge-gateway` block `/v1/delegations/exchange` externally?
2. **Q2:** Why does `SectorProfileService` assign `HEALTHCARE` and `ENERGY_INDUSTRIAL` a lower `max_autonomy_level` (`2`) than `FINANCIAL_SERVICES` (`3`), while keeping `requires_dual_approval = TRUE` for both?
3. **Q3:** At which exact stage does `PiiPhiScrubber` sanitize emails, tokens, and personal data—before disk/AI storage or only when exporting reports?
4. **Q4:** What is the difference between `REJECTED`, `PROVISIONAL`, and `VERIFIED` inside `S04 QualificationEngine`?
5. **Q5:** What happens if someone manually edits a node directly in Neo4j Browser (`:7474`) instead of going through `S06 Neo4jGraphGateway`?

<details>
<summary><strong>Click to reveal Module 2 Answer Key</strong></summary>

1. **A1:** Short 30-second RS256 delegation JWTs tightly limit damage if an internal service token is ever captured mid-flight. `edge-gateway` blocks `/v1/delegations/exchange` publicly so untrusted external callers can never impersonate internal delegation requests.
2. **A2:** Healthcare (patient clinical safety / PHI) and Energy/Industrial (cyber-physical IT/OT actuation boundaries) carry catastrophic real-world harm risks if over-automated, so UACRF caps autonomous scope strictly (`2`) and always insists on two-person sign-off before production changes.
3. **A3:** **At ingestion (`S03 discovery-service`) before writing to disk (`discovery.telemetry_observation`) or passing context to AI (`S09`).** Prompt inputs to outbound LLMs are scrubbed again for defense-in-depth.
4. **A4:** `REJECTED` blocks synthetic/unverified sources outright (Patent 4); `PROVISIONAL` marks stale/incomplete lineage telemetry (not trusted for green health assertions); only `VERIFIED` fresh/provenance-bound batches feed downstream `S06` graphs and `S05` risk evaluations.
5. **A5:** `GraphDriftReconciler` compares PostgreSQL `graph.projected_*` state against Neo4j, detects the unauthorized mismatch, and marks the graph **`DRIFTED`**, freezing downstream policy decisions from trusting corrupted topology.

</details>

---

**Next step:** Learn how UACRF scores risk, detects hidden cloud single points of failure (`P5`), enforces OPA & Two-Person approvals (`P2`/`P3`), and auto-rolls back failures across 8 layers (`P6`) in **[Module 3: Rules, Assessments, Policy & Durable Recovery (`S05`, `S07`, `S10`, `S11`)](03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md)**.
