# Module 1 — Foundations & Why UACRF Exists

> **Core Idea in One Sentence:** Normal monitoring guesses when telemetry disappears, mixes AI hunches with production power, and leaves weak paper trails; UACRF solves all three with **fail-closed determinism, cryptographic proof, and bounded automation**.

---

## 1. The Everyday Problem UACRF Solves

Imagine you run an online pharmacy or payment platform spread across **AWS**, **Google Cloud**, **Azure**, and **Oracle Cloud**, plus an AI customer assistant.

At 2:14 AM, orders suddenly fail. Look at what happens in typical tools:

1. **Blind Monitoring Lies:** A dashboard shows green checkmarks because the metric collector died 10 minutes ago and the chart shows stale cached numbers.
2. **Hidden Single Points of Failure:** You think you are multi-region, *until* both regions fail because they share the same DNS provider or encryption key (`KMS_KEY`).
3. **Runaway Bots or Runaway Humans:** Either an AI bot restarts the wrong database during panic, or an overworked engineer approves their own emergency change with zero second pair of eyes.
4. **Post-Outage Finger Pointing:** Two weeks later, regulators ask *"Who approved this failover and what did the topology look like at 2:15 AM?"*—and nobody can prove the logs weren't edited afterward.

**UACRF was engineered specifically to close every one of those gaps.**

---

## 2. The Four Pillars ("Why Everything Looks the Way It Does")

Think of UACRF as having four non-negotiable engineering rules:

### Pillar 1 — Advice Is NOT Authority (`ADR-002`)
AI agents (`S09 advisory-service`) and statistical forecasters (`S13` inside `knowledge-service`) are smart advisors sitting *outside* the steering wheel.
- **Analogy:** A GPS co-pilot suggests turning left, **but** only the deterministic brakes and steering rules (`S05 objectives-service`, `S10 policy-service`, `S11 recovery-service`) actually touch the road.
- An AI agent can recommend an action and spot root causes—it can **never** bypass OPA policy, skip two-person approval, or send raw cloud commands.

### Pillar 2 — Never Guess When Blind ("Fail-Closed Unknowns")
In `S04 evidence-service` (`QualificationEngine`) and `S05 objectives-service` (`CoreRuleEvaluator`), missing, synthetic, or stale data **never** quietly degrades into a cozy green `"OK"`.
- If required telemetry is missing or stale, `CoreRuleEvaluator` immediately triggers rule `GOV-TEL-001` and forces `RiskState = UNKNOWN`.
- In `evidence-service`, fabricated or unverified signals fail qualification (`REJECTED` or `PROVISIONAL`) under **No-Synthetic-Fallback (Patent 4)**.

### Pillar 3 — Right Database for the Right Job ("Polyglot Persistence")
Instead of jamming everything into one generic store:
- **PostgreSQL 17 (`12` stateful services)** holds tenant-isolated records under **`FORCE ROW LEVEL SECURITY`** (`V2__enable_rls.sql`) and atomic outbox events (`V3__outbox.sql`).
- **Neo4j `5.26`** stores deep multi-hop dependency graphs—and **only `S06 graph-service`** is allowed to write to it (`Neo4jGraphGateway`), checking every label against the `58`-node / `55`-relationship ontology in `uacrf-contracts`.
- **WORM Object Storage (S3 Object Lock / GCS / Azure / OCI / MinIO)** locks immutable evidence blobs so neither hackers nor administrators can silently rewrite history.
- **Temporal `1.25`** executes recovery steps as crash-resilient durable sagas with automatic undo (`compensate`).

### Pillar 4 — Two-Person Control & Single-Use Keys
No single person approves their own production recovery (`SELF_APPROVAL_FORBIDDEN`). Once approved, `S10` issues an **RS256-signed single-use authorization envelope** (`BoundedRecoveryAuthorization`) containing a cryptographic `nonce`, target cap, traffic cap, and short expiration. Once `S11` writes that `nonce` into PostgreSQL `recovery.consumed_nonce`, that token is dead forever—impossible to replay.

---

## 3. Maturity Progression & Product SKUs

UACRF grows with an organization's maturity instead of forcing risky automation on Day 1:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    Core["Stage 1: Core Deterministic\nRules + Graph + Sealed Audits"] --> Quant["Stage 2: Quantitative Shadow\nSurvival S(t) & RCI(t) Scoring"]
    Quant --> Adapt["Stage 3: Adaptive Bounded Recovery\nPolicy Gates + Temporal Sagas + Learning"]

    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    class Quant,Adapt advisoryStyle;
```

And externally, the platform maps cleanly onto **four commercial SKUs** tracked by `S14 reporting-service`:

| SKU | What Customers Get | Main Services Involved |
|---|---|---|
| **`Assess`** | Multi-cloud inventory, path-independence certification (`P5`), cryptographically sealed resilience reports (`P1`) | `S02`, `S03`, `S04`, `S06`, `S07` |
| **`Control`** | Continuous SLO/RTO/RPO objectives, deterministic multi-layer risk state evaluation (`INF-*`..`AI-*`), import conflict staging | `S05`, `S10` |
| **`Recover`** | Two-person & break-glass approvals, OPA + graph-delta checks (`P2`), Temporal recovery sagas, 8-layer validation + rollback (`P3`, `P6`) | `S10`, `S11`, `S09`, `S08/S12/S13` |
| **`Evidence`** | Write-once (WORM) evidence packages, independent replay checks, OSCAL `1.1.2` SSP exports, watermarked Assurance Rooms | `S04`, `S07`, `S14` |

---

## 4. Two Invisible Protections Inside Every Stateful Service

Every time a stateful UACRF microservice (`12` PostgreSQL services) writes or reads data, two quiet libraries from [`libs/uacrf-outbox`](../../libs/uacrf-outbox) run underneath:

1. **Database-Level Tenant Walls (`TenantRlsDataSource`):** Before a single SQL query runs, PostgreSQL receives the caller's `app.tenant_id`. Because every table's `V2__enable_rls.sql` turns on `FORCE ROW LEVEL SECURITY`, even a bug in SQL `WHERE` clauses cannot leak Tenant A's rows to Tenant B.
2. **Guaranteed Event Publishing (`OutboxKafkaRelay`):** Domain data and its outgoing Kafka event row (`integration.outbox_event`) commit in **one atomic SQL transaction**. Background workers then claim rows with leased locks (`OutboxRelayPolicy`) so events never get lost if a pod restarts.

---

### Quick Checkpoint (Before Moving to Module 2)
- Why does `CoreRuleEvaluator` return `UNKNOWN` instead of `NORMAL` when metrics expire? *(Fail-closed safety—never assume healthy when blind.)*
- Can `advisory-service` (`S09`) directly trigger a failover? *(No—Advice Is Not Authority.)*
- What enforces tenant isolation even if Java code forgets a `WHERE tenant_id = ?` filter? *(PostgreSQL `FORCE ROW LEVEL SECURITY` via `TenantRlsDataSource` + `V2__enable_rls.sql`.)*
