# Module 1 — Foundations & Why UACRF Exists

> **Navigation:** [Syllabus](README.md) · [<- Module 0: Beginner Primer](00_START_HERE_ABSOLUTE_BEGINNERS_PRIMER.md) · **Module 1: Foundations** · [Next -> Module 2: Discovery, Evidence & Graph](02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md)
>
> **Level:** `Level 1 — Foundations` · **Time:** `35 minutes` · **Prerequisites:** [Module 0](00_START_HERE_ABSOLUTE_BEGINNERS_PRIMER.md) *(or basic familiarity with APIs & cloud servers)*

> **Core Idea in One Sentence:** UACRF unifies **operational resilience** (keeping critical multi-cloud & AI customer journeys online) with **executable governance** (**zero-assumption determinism, OPA/two-person custody, bounded 8-layer recovery, and WORM/OSCAL cryptographic proof across 7 core patents `P1`–`P7`**)—sitting underneath GRC and APM tools without letting AI hunches hijack production.

---

## 1. The Everyday Problem UACRF Solves

Imagine you run an online pharmacy or payment platform spread across **AWS**, **Google Cloud**, **Azure**, and **Oracle Cloud**, plus an AI customer assistant.

At 2:14 AM, orders suddenly fail. Look at what happens in typical tools:

1. **Stale Dashboards Create False Confidence:** A dashboard shows green checkmarks because the metric collector died 10 minutes ago and the chart shows stale cached numbers.
2. **Hidden Single Points of Failure:** You think you are multi-region, *until* both regions fail because they share the same DNS provider or encryption key (`KMS_KEY`).
3. **Runaway Bots or Runaway Humans:** Either an AI bot restarts the wrong database during panic, or an overworked engineer approves their own emergency change with zero second pair of eyes.
4. **Post-Outage Finger Pointing:** Two weeks later, regulators ask *"Who approved this failover and what did the topology look like at 2:15 AM?"*—and nobody can prove the logs weren't edited afterward.

**UACRF was engineered specifically to close every one of those gaps.** *(For the complete 10-problem industry benchmark & live implementation breakdown—citing Uptime Institute, New Relic, IBM, Flexera, Verizon DBIR, DORA, and SecurityScorecard—see [Problems Solved & Benchmarks](../PROBLEMS_SOLVED_AND_BENCHMARKS.md).)*

---

## 2. The Four Pillars ("Why Everything Looks the Way It Does")

Think of UACRF as having four non-negotiable engineering rules. Each pillar below is explained first in plain English, then mapped to exact UACRF components:

### Pillar 1 — Advice Is NOT Authority (`ADR-002`)
- **Novice Picture:** A GPS co-pilot suggests turning left, **but** only the deterministic brakes and steering rules actually touch the road. Even the smartest co-pilot is never allowed to yank the wheel mid-highway without passing safety checks.
- **Engineered Reality:** AI agents (`S09 advisory-service`) and statistical forecasters (`S13` inside `control-core` `knowledge`) are read-only advisors. Deterministic policy rules (`S05 objectives`, `S10 policy` in `control-core`, plus `S11 recovery-service`) hold execution authority. An AI agent can recommend a root cause—it can **never** bypass OPA policy, skip two-person approval, or send raw cloud commands.

### Pillar 2 — Never Guess When Blind ("Zero-Assumption Unknowns")
- **Novice Picture:** If a smoke detector loses battery power, a safe building system rings a trouble alarm—it does *not* blink green pretending there is no smoke.
- **Engineered Reality:** In `S04` (`control-core` `evidence` `QualificationEngine`) and `S05` (`control-core` `objectives` `CoreRuleEvaluator`), missing, synthetic, or stale data **never** quietly degrades into a cozy green `"OK"`.
  - If required telemetry is missing or stale, `CoreRuleEvaluator` immediately triggers rule **`GOV-TEL-001`** and forces **`RiskState = UNKNOWN`**.
  - In `S04 evidence`, fabricated or unverified signals fail qualification (`REJECTED` or `PROVISIONAL`) under **No-Synthetic-Fallback (Patent 4)**.

### Pillar 3 — Right Database for the Right Job ("Polyglot Persistence")
- **Novice Picture:** You wouldn't track family photos inside a financial ledger or draw a city subway map inside a spreadsheet. UACRF uses four specialized vaults instead of cramming everything into one database:
- **Engineered Reality:**
  - **PostgreSQL 17 (`12` RLS schemas)** holds tenant-isolated records under **`FORCE ROW LEVEL SECURITY`** (`V2__enable_rls.sql`) and atomic outbox events (`integration.outbox_event` in `V1__init_*.sql`).
  - **Neo4j `5.26`** stores deep multi-hop dependency graphs—and **only `S06` (`control-core` `graph`)** is allowed to write to it (`Neo4jGraphGateway`), checking every label against the `58`-node / `55`-relationship ontology in `uacrf-contracts`.
  - **WORM Object Storage (S3 Object Lock / GCS / Azure / OCI / MinIO)** locks immutable evidence blobs so neither hackers nor administrators can silently rewrite history.
  - **Temporal `1.25`** executes recovery steps as crash-resilient durable sagas with automatic undo (`compensate`).

### Pillar 4 — Two-Person Control & Single-Use Keys
- **Novice Picture:** Nuclear launch keys and bank vaults require **two different officers** turning separate keys—and a single-use paper boarding pass is torn in half at the gate so nobody can reuse it an hour later.
- **Engineered Reality:** No single person approves their own production recovery (`SELF_APPROVAL_FORBIDDEN`). Once approved, `S10` issues an **RS256-signed single-use authorization envelope** (`BoundedRecoveryAuthorization`) containing a cryptographic `nonce`, target cap, traffic cap, and short expiration. Once `S11` writes that `nonce` into PostgreSQL `recovery.consumed_nonce`, that token is dead forever—impossible to replay.

### Putting the Four Pillars Together: One Adaptive Closed Loop

Instead of acting like four disconnected tools, these pillars close into one continuous loop:
1. **Observe & Qualify (`S03` → `S04` → `S06`):** Read-only collectors feed WORM-verified truth and drift-checked multi-layer dependency graphs (`UNKNOWN` if blind).
2. **Assess & Decide (`S07` → `S05` → `S10`):** Shared-fate checks (`P5`), deterministic rules, Critic-checked AI triage (`P7`), and zero-assumption `OPA` + two-person approvals gate every candidate change within the tenant's sector autonomy cap (`S02`).
3. **Verify & Learn (`S11` → `S08` → `S14`):** By default, engineers execute Human-in-the-Loop `PROPOSED_AWAITING_HUMAN` plans and click **Confirm & Verify** on `/recover` against live read-only `S05` health checks (or opt into Temporal 8-layer auto-rollback with separate `NFR-SEC-003` write credentials), while dual-reviewed `Learn -> Adapt` proposals update thresholds/runbooks safely and `S14` seals OSCAL audit proof.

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

Externally, the platform maps onto **commercial product SKUs** tracked by `S14` (`control-core` `reporting` module, covering 4 primary pillars plus enterprise add-ons in [Platform Reference](../Platform-reference.md)):

| SKU | What Customers Get | Main Services Involved | Where to See It in `UX01` (`:8080`) |
|---|---|---|---|
| **`Assess`** | Multi-cloud inventory, path-independence certification (`P5`), cryptographically sealed resilience reports (`P1`) | `S02`, `S03`, `S04`, `S06`, `S07` | `/journeys`, `/services`, `/dependencies`, `/assess` |
| **`Control`** | Continuous SLO/RTO/RPO objectives, deterministic multi-layer risk state evaluation (`INF-*`..`AI-*`), import conflict staging | `S05`, `S10` | `/control`, `/control/approvals` |
| **`Recover`** | Two-person & break-glass approvals, OPA + graph-delta checks (`P2`), Temporal recovery sagas, 8-layer validation + rollback (`P3`, `P6`) | `S10`, `S11`, `S09`, `S08/S12/S13` | `/recover`, `/advisory`, `/knowledge`, `/models` |
| **`Evidence`** | Write-once (WORM) evidence packages, independent replay checks, OSCAL `1.1.2` SSP exports, watermarked Assurance Rooms | `S04`, `S07`, `S14` | `/evidence`, `/assurance` |

---

## 4. Two Invisible Protections Inside Every Stateful Service

Every time any stateful UACRF schema (`12` PostgreSQL RLS schemas across `control-core`, `discovery-service`, `recovery-service`, and `advisory-service`) reads or writes data, two quiet libraries from [`libs/uacrf-outbox`](../../libs/uacrf-outbox) run underneath:

1. **Database-Level Tenant Walls (`TenantRlsDataSource`):**
   - *Plain English:* Imagine a shared office filing cabinet where every drawer checks your company ID badge electronically before unlocking—even if a clumsy clerk asks for *"all files"*.
   - *Under the Hood:* Before a single SQL query runs, PostgreSQL receives the caller's `app.tenant_id`. Because every table's `V2__enable_rls.sql` turns on **`FORCE ROW LEVEL SECURITY`**, even a bug in Java SQL `WHERE` clauses cannot leak Tenant A's rows to Tenant B.
2. **Guaranteed Event Publishing (`OutboxKafkaRelay`):**
   - *Plain English:* Saving an order receipt and dropping its notification letter into the mailbox happen atomically at the exact same instant—never half-done.
   - *Under the Hood:* Domain data and its outgoing Kafka event row (`integration.outbox_event`) commit in **one atomic SQL transaction**. Background workers then claim rows with leased locks (`OutboxRelayPolicy`) so events never get lost if a pod restarts.

---

## 5. Hands-On Exploration Exercise (10 Minutes)

If your local stack (`docker compose --profile uacrf up -d --build`) is running:
1. Open **`http://127.0.0.1:8080/`** and inspect the top navigation cards (`Journeys`, `Services`, `Control`, `Assess`, `Evidence`, `Assurance`).
2. Open **`http://127.0.0.1:8490/`** (Chaos Workbench), pick **`AWS Retail Store` (`aws-retail`)**, and click **`7. Telemetry Blackout (UNKNOWN)`**.
3. Switch back to **`http://127.0.0.1:8080/control`** and notice how missing metrics never render green—they flip directly to **`UNKNOWN`** (`GOV-TEL-001`).

---

## 6. Module 1 Self-Check Quiz

1. **Q1:** Why does `CoreRuleEvaluator` (`S05`) return `UNKNOWN` instead of `NORMAL` when metrics expire?
2. **Q2:** Can `advisory-service` (`S09`) directly trigger a database restart or traffic failover when it is 99% confident?
3. **Q3:** What stops Tenant A from accidentally reading Tenant B's secrets if a developer forgets a `WHERE tenant_id = ?` clause in a SQL query?
4. **Q4:** Why does UACRF use **S3 Object Lock / WORM storage** for evidence blobs alongside PostgreSQL?
5. **Q5:** What prevents an already-executed emergency recovery token (`BoundedRecoveryAuthorization`) from being replayed an hour later?

<details>
<summary><strong>Click to reveal Module 1 Answer Key</strong></summary>

1. **A1:** **Zero-assumption safety (`GOV-TEL-001`)**: monitoring must never pretend a service is healthy (`NORMAL`) when it has gone blind due to stale or missing telemetry.
2. **A2:** **No.** Under **Advice Is Not Authority (`ADR-002`)**, `S09` only writes advisory findings; only `S10` (OPA + human approval) and `S11` (Temporal recovery orchestrator) possess bounded execution authority.
3. **A3:** PostgreSQL **`FORCE ROW LEVEL SECURITY`** (`V2__enable_rls.sql`) paired with `TenantRlsDataSource`, which binds `app.tenant_id` on every database connection.
4. **A4:** PostgreSQL handles live queries and updates, whereas **WORM** (Write-Once-Read-Many) locks historical evidence packages with immutable retention and SHA-256 checksums so nobody—not even a rogue administrator—can secretly rewrite audit proof.
5. **A5:** Every single-use token carries a unique `nonce`; before executing, `S11` atomically inserts that `nonce` into `recovery.consumed_nonce`, burning the pass permanently after one use.

</details>

---

**Next step:** Deep dive into how telemetry enters cleanly and builds the dependency graph in **[Module 2: Identity, Discovery, Sectors, Evidence & Graph (`S01`–`S06`)](02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md)**.
