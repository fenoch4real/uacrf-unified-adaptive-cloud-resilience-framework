# Module 0: Start Here — Cloud, Microservices & Resilience From Scratch

> **Navigation:** [Syllabus & Learning Tracks](README.md) · **Module 0: Absolute Beginner Primer** *(You are here)* · [Next -> Module 1: Foundations & Why UACRF Exists](01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md)
>
> **Level:** `Level 0 — Absolute Novice` · **Estimated Time:** `25–35 minutes` · **Prerequisites:** `None` (no coding, cloud, or security experience required)

---

## Welcome: If You Have Never Worked With Cloud Software Before

You do **not** need to know Java, Python, Docker, Kubernetes, or cybersecurity acronyms before reading this guide. By the end of Module 0, you will understand:
1. How modern websites and apps actually work behind the scenes.
2. What breaks in real-world cloud systems—and why standard monitoring dashboards often fail when it matters most.
3. What UACRF actually does using an everyday **Air-Traffic Control** picture.
4. How to click through a live running UACRF portal (`:8080`) and interactive Chaos Workbench (`:8490`) in 10 minutes without writing code.
5. Every acronym and internal UACRF code (`S01`–`S14`, `P1`–`P7`, `OPA`, `RLS`, `WORM`, `SLI`/`SLO`, `PITR`) translated into plain English.

---

## 1. How Modern Apps Actually Work (Without Jargon)

Imagine ordering groceries online on your phone. Even though it looks like one simple website, behind the curtain an enterprise system behaves like a busy restaurant kitchen with specialized stations.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}}}%%
flowchart LR
    Phone["Customer Phone\n(Browser / App)"] -->|"1. Waiter carries order\n(API Request)"| Door["Front Reception\n(Edge Gateway)"]
    Door -->|"2. Check identity badge\n(JWT Token)"| Store["Checkout Microservice\n(One Small Kitchen Station)"]
    Store -->|"3a. Write order receipt\n(Relational Database: Postgres)"| Ledger["Order Ledger\n(Tables & Rows)"]
    Store -->|"3b. Mail receipt event\n(Message Queue: Kafka / Redpanda)"| Queue["Internal Post Office\n(Async Events)"]
    Store -->|"3c. Ask dependency map\n(Graph Database: Neo4j)"| Map["City Utility Map\n(Who Depends on Whom)"]

    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef safeStyle fill:#ecfdf5,stroke:#059669,color:#065f46,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Phone triggerStyle;
    class Door,Store safeStyle;
    class Ledger,Queue,Map storageStyle;
```

Here are the **seven building blocks** shown above, explained from zero:

| Term You Will Hear | Everyday Analogy | What It Actually Does |
|---|---|---|
| **Server & Cloud (`AWS`, `GCP`, `Azure`, `OCI`)** | Renting kitchen space in different cities instead of owning a building | **The Cloud** means renting computers (`servers`), storage drives, and databases over the internet from providers like Amazon (`AWS`), Google (`GCP`), Microsoft (`Azure`), or Oracle (`OCI`). |
| **Modulith & Trust Pods** | Central kitchen + isolated security docks (one team prepares recipes safely inside `control-core`, separate hardened docks handle external feeds, recovery, and AI) | UACRF consolidates its `9` core governance capabilities (`S01`, `S02`, `S04`–`S08`, `S10`, `S12`–`S14`) inside one **Spring Modulith** (`control-core :8082`) plus **four dedicated pods** separated by trust boundary: unified `EDGE01`+`UX01` (`:8080`), `S03` Discovery (`:8084`), `S11` Recovery (`:8090`), and `S09` AI Advisory (`:8092`), plus optional `ml-trainer` (`:8094`). |
| **API & JSON** | The restaurant waiter + standardized paper order ticket | An **API** (Application Programming Interface) is how two computer programs talk to each other over HTTP (`GET` to read, `POST` to submit). They pass structured text notes called **JSON** (key-value labels like `{"service": "checkout", "latencyMs": 142}`). |
| **Container & Docker** | Standardized shipping containers that snap onto any ship or truck | On different laptops, software often fails ("worked on my machine!"). **Docker** packages each UACRF service + its exact runtime inside a sealed box called a **container**. **Docker Compose** launches the stack together locally; **Kubernetes (`Helm`)** runs and heals containers across fleets of production servers. |
| **Database (`PostgreSQL`) vs. Graph Database (`Neo4j`)** | Filing cabinet / spreadsheet **vs.** Spiderweb subway map | **PostgreSQL** stores orderly tables of rows (invoices, user permissions, tenant policies). **Neo4j** stores *connections* (`Frontend -> calls -> Checkout -> reads -> Database`), which is vastly better for answering *"If this database breaks, which customer journeys collapse?"* |
| **Message Queue (`Kafka` / `Redpanda`)** | Certified internal mailroom | Instead of making Service A freeze while waiting for Service B to answer, Service A drops an event letter into a **Message Queue** (`Redpanda` in local Dev/Eval, `Kafka` in Prod). Service B picks it up reliably without dropping messages. |
| **Identity Badge (`OIDC`, `JWT`, `Keycloak`)** | Keycard printed at building security desk | Rather than sharing passwords across internal services, you sign in once at a central **Identity Provider (`IdP`)** like **Keycloak**. It prints a digitally signed short-lived wristband called a **JWT token** proving *who you are*, *which tenant organization you belong to*, and *what roles you hold*. |

### Quick Decoder: Common HTTP Numbers You Will See in Logs & Tests
Whenever UACRF receives or blocks a request, it replies with a standard 3-digit web code:
- **`200 OK` / `201 Created` / `202 Accepted`:** Request succeeded (`202` means accepted into a queue/workflow to finish asynchronously).
- **`401 Unauthorized`:** Missing or fake login badge (no valid `JWT`).
- **`403 Forbidden`:** You *are* signed in, **but** your role is not allowed to perform this action (for example, trying to approve your own change or crossing into another tenant's data).
- **`409 Conflict`:** Safe refusal because the state changed underneath you (for example, a cloud dependency map changed while an approval was waiting, so UACRF voids the stale approval!).
- **`422 Unprocessable Entity`:** UACRF understood your request format, **but** a mandatory safety rule rejected it (such as prompt injection blocked by AI firewall, fake/synthetic fallback telemetry forbidden, or policy engine OPA unreachable).
- **`503 Service Unavailable`:** A backend server is down or still booting up.

---

## 2. What Goes Wrong in the Cloud (Reliability Terms in Plain English)

Imagine running an online store where **Checkout** depends on **Cart Cache (Redis)**, **Orders Database (Postgres)**, **Payment Gateway**, and **Cloud KMS** (the digital lockbox holding encryption keys). Now imagine one of four things happens at 2:00 AM:

1. **Silent Telemetry Blackout:** The monitoring cable unplugs. A bad dashboard keeps displaying its *last known green score* from an hour ago—tricking operators into thinking Checkout is healthy while customers fail to pay.
2. **Shared Invisible Bottleneck:** Team A hosts Checkout on **AWS** and Team B hosts Backups on **GCP**—"multi-cloud redundant!" Except both rely on the **exact same single Identity Provider (`IdP`)** or encryption **KMS**. When that single hidden lockbox hiccups, *both* clouds collapse together.
3. **Blind Auto-Healing Runs Amok:** An automated bot sees slow Checkout, restarts the database repeatedly (making queues worse), or deletes data permanently instead of pausing to ask a human.
4. **Over-Trusting AI Chatbots:** An operator asks an LLM chatbot *"Fix checkout!"*. The AI hallucinates a non-existent root cause—or worse, executes an unapproved command without checking safety blast radius.

Before we show how UACRF solves all four, learn these **four reliability metrics**:

- **SLI (*Service Level Indicator*):** A live thermometer measurement. Example: *"What percentage of Checkout requests succeeded in under 500 milliseconds over the last 5 minutes?"*
- **SLO (*Service Level Objective*):** Your promise/target bar for that thermometer. Example: *"99.9% of Checkouts must succeed in under 500ms."* When the SLI drops below the SLO, UACRF flags an objective breach!
- **RTO (*Recovery Time Objective*):** Maximum acceptable downtime clock. Example: UACRF's target disaster restore time for its own database is **`RTO <= 4 hours` (`14,400 seconds`)**.
- **RPO (*Recovery Point Objective*):** Maximum acceptable data loss window measured backward in time (e.g., *"No more than 5 minutes of transactions lost during a sudden hardware fire"* — achieved using backups + write-ahead transaction logs called **PITR**).

---

## 3. Meet UACRF in 5 Minutes: The "Air-Traffic Control" Loop

**UACRF** stands for **Unified Adaptive Cloud Resilience Framework**. It does **not** replace your apps—it sits alongside them across `AWS`, `GCP`, `Azure`, `OCI`, and `Kubernetes` like **Air-Traffic Control** above multiple airlines.

Think of UACRF as enforcing one unbreakable golden law:

> [!IMPORTANT]
> **Advice is never authority.**
> No monitoring dashboard guess, no static architecture diagram, and no AI chatbot is allowed to directly touch live production infrastructure. Every proposed change must pass **fresh verified proof -> live dependency blast-radius math -> deterministic policy check -> human sign-off (two-person custody in production) -> tamper-proof audit trail**.

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}}}%%
flowchart LR
    Step1["1. Observe & Verify\n(Discover clouds + scrub PII\n+ freeze stale signals as UNKNOWN)"] --> Step2["2. Map Blast Radius\n(Neo4j dependency graph\n+ hidden KMS/IdP/DNS links)"]
    Step2 --> Step3["3. Gate by Policy & Humans\n(OPA Rules + Two-Person Approval\n+ Single-Use Signed Token)"]
    Step3 --> Step4["4. Execute & Prove 8 Layers\n(Bounded Temporal Recovery\n+ Auto-Rollback if ANY layer fails)"]
    Step4 --> Step5["5. Learn, Adapt & Prove Audit\n(Dual-approved improvements\n+ SOC 2 / DORA / HIPAA / OSCAL)"]

    classDef safeStyle fill:#ecfdf5,stroke:#059669,color:#065f46,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef infoStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    class Step1,Step2 infoStyle;
    class Step3,Step4 triggerStyle;
    class Step5 safeStyle;
```

---

## 3B. How Real-World Organizations Adopt UACRF (Assessment First -> Steady State)

In real life, cloud providers know *which servers and AI endpoints exist*, **not** which business workflow makes money or how much downtime costs per hour. UACRF therefore never tries to auto-mutate production on Day 1. Instead, teams adopt UACRF across four practical stages and right-size scope across four complexity tiers:

1. **Stage 1 — Read-Only Discovery & IaC Tagging (`Days 1–4`, Zero Write Risk):** Connect read-only IAM roles (`AWS`, `GCP`, `Azure`, `OCI`) and `OTel`/metrics feeds (`S03`). Standardized tags (`uacrf_service`, `uacrf_workload_kind = "AGENT"`, `uacrf_ai_fallback = "deterministic-rules"`) automatically group assets (`0.90 CONFIRMED`) in `/services#promotion-inbox`.
2. **Stage 2 — 60-Minute Journey & Two-Person BIA Workshop (`Days 4–6`):** Engineering, Product, and Finance/Risk meet to map top Customer Journeys (like *Checkout*), bind entry services and AI agents to ordered steps, and dual-approve `$ / hr` or patient impact tolerances (`S02`).
3. **Stage 3 — Baseline SPOF & AI Assessment (`Weeks 1–2`, `M2` Readout):** Run `/dependencies`, `/ai-dependencies`, `/models`, and `/assess` (`P5` + `P1`) to surface hidden cross-region `KMS`/`IdP`/`DNS` traps and unverified AI fallbacks *before* touching recovery automation.
4. **Stage 4 — Shadow Burn-In & Guarded Recovery (`Week 3+`):** Keep recovery in `DRY_RUN_SIMULATED` and ML models in `SHADOW` until OPA, Two-Person Custody, and PITR/`k6` baselines are proven.

| Implementation Tier | Typical Footprint | Recommended Rollout Window | Key Governance Milestone |
|---|---|---|---|
| **1 · Simple** | `1` cloud, `1` Customer Journey (`4–8` services, `0–1` AI) | `1–2` Weeks (`SKU-ASSESS` Pilot) | First `P5` SPOF & `P1` signed assessment dossier |
| **2 · Medium** | `2` clouds + K8s, `2–3` Journeys, `2–3` AI agents | `3–4` Weeks | Continuous SLO monitoring, ChatOps freeze & CI SPOF gate |
| **3 · Complex** | `3–4` clouds (`AWS+GCP+Azure+OCI`), `4–8` Journeys, `4+` AI agents | `4–6` Weeks | Customer-hosted Helm + Istio, PITR/`k6` & HITL recovery |
| **4 · Highly Complex** | Regulated multi-BU sovereign enclave + OT/IT + `10+` AI pipelines | `8–12` Weeks | FIPS `140-3`, `max_autonomy=2`, 8-layer Temporal `P6` & `E4` Assurance Rooms |

---

## 4. Your First 10 Minutes Clicking Through Live UACRF (No Code Needed)

If your local stack is running (`docker compose --profile uacrf up -d --build` from the repository root), open **two browser tabs** side by side:

1. **Tab A — UACRF Operator Portal (`EDGE01` + `UX01`):** [http://127.0.0.1:8080/](http://127.0.0.1:8080/)
2. **Tab B — Chaos Simulation Workbench (`chaos-workbench`):** [http://127.0.0.1:8490/](http://127.0.0.1:8490/)

Try this 5-click guided tour to watch UACRF react in real time:

| Step | Where to Click | What You Will See (Plain English) |
|---|---|---|
| **1. Inspect the Fleet & Safety Posture** | Tab A -> `/` (**Overview**) & `/journeys` (**Customer Journeys**) & `/services` (**Service Catalog**) | Overview highlights live Zero-Assumption control state, normalized cloud feeds (`AWS`, `GCP`, `Azure`, `OCI`), AI agent fallback proofs, `P5` SPOF blockers, and enforced safety guarantees. Apps are organized into **Customer Journeys** (like *"Checkout"* with approved financial impact) and normalized services/AI agents. |
| **2. Pick a Sample or Terraform Topology** | Tab B (`:8490`, or launch via **Open Chaos Sandbox (:8490)** on Tab A `/setup` and click **Quick Guide** in the top bar anytime) -> Confirm mode banner says **Live UACRF** -> Click **`GCP Online Boutique`**, **`AWS Retail Store`**, or **`Terraform 4-Cloud Complex Lab`** (`tf-lab-all`), or customize **`AWS`/`GCP`/`Azure`/`OCI` + SPOFs** | Tab B models realistic multi-cloud architectures *outside* UACRF and pushes read-only connectors, `19`-node dependencies (including normalized AI agents & `USES_MODEL` edges), journeys, AI fallback/model cards, and `P5` path checks into Tab A (`/dependencies`, `/agents`, `/ai-dependencies`, `/models`, `/control`, `/assess`) while keeping UACRF clean of demo configs. |
| **3. Stream Telemetry & Inject a Fault** | Tab B (`:8490`) -> Toggle **Enable Live Telemetry Stream** (or click **Emit 1 Tick Now**) to send realistic waveforms across all `12` UACRF surfaces -> Then test **Compute & DB Pool Brownout** or **Pod Eviction & CPU Saturation** | Live signals stream cleanly through `AWS`/`GCP`/`Azure`/`OCI`, Inventory, Correlation Dedup, `OTel OTLP`, `Prometheus`, `Datadog`, `PagerDuty v3`, `Traversal AI-SRE`, and full-fleet `S05` Control evaluations (up to `24` targets per tick) in the filterable `25`-row `/settings/connections` feed and `/control`. Operational fault drills preserve your active topology instead of wiping it, and **Reset Healthy** returns the waveform back to `diurnal_healthy`. |
| **4. Inspect Evidence, Policy & Approvals** | Tab A -> **`/evidence`** (WORM Audit Records), **`/control`** (Propose Bounded Recovery), **`/control/approvals`** (Two-Person Custody Queue + `409` P2 Widening check), **`/recover`** (8-layer P6 check & `CONSUMED`/`EXPIRED` single-use JWS custody) | Notice how UACRF **does not silently act in production**. Even when an outage occurs, proposals wait with clear rationale, blast radius, and separation between the requester and the second approver. |
| **5. Test Safety Blocks** | Tab B (`:8490`) -> Click **`Test Prompt Injection Payload`**, **`OPA Gate Outage`**, **`Post-Recovery Probe Failure`**, and **`Telemetry Blackout`** -> Check Tab A **`/advisory`**, **`/control`**, and **`/assurance`** | Watch prompt injection stop cleanly (`HTTP 422`), OPA fail closed (`OPA_UNAVAILABLE_FAIL_CLOSED`), telemetry blackout pause stream emission so freshness expires to amber **`UNKNOWN`** without wiping your configured topology, and **`/assurance`** render the 15-control compliance crosswalk & OSCAL `1.1.2` export. |

> [!TIP]
> You will explore every single screen of `UX01` (all `32` registered portal routes across `27` views on `:8080`, including the topbar **Environment Switcher**, **`/help`** Guided Playbook & **`Quick Guide`** drawer, **`/setup`** clean 4-step Onboarding & external Chaos Sandbox link, **`/settings/connections`**, `/assess`, `/dependencies` auto-fitted full-visibility graph, `/resources`, `/compute`, `/recover`, `/knowledge`, `/models`, `/webhooks`, `/assurance`, and `/settings/admin-suite`) across Modules `02`–`04`.

---

## 5. Complete UACRF Dictionary & Decoder Ring (Zero-Jargon Cheat Sheet)

Bookmark this section. Whenever another module mentions a short code, look it up right here:

### A. Platform Safety & Infrastructure Acronyms
| Acronym / Term | Full Name | Plain-English Meaning |
|---|---|---|
| **`API` / `REST`** | Application Programming Interface | Web address (`URL`) rules allowing programs to read/write structured `JSON` messages. |
| **`OPA` & `Rego`** | Open Policy Agent | External rulebook engine running alongside UACRF (`baseline.rego`). Think of `Rego` as strict written legal contracts (`DENY` unless rules explicitly permit). **Zero-assumption** means if OPA is offline, nothing risky is allowed. |
| **`IdP` / `Keycloak`** | Identity Provider | Central digital passport office issuing login sessions (`OIDC`) and cryptographically signed badges (`JWT`). |
| **`RBAC`** | Role-Based Access Control | Job-title permissions (`RESILIENCE_OPERATOR`, `SECURITY_APPROVER`, `TENANT_ADMIN`, `AUDITOR`, etc.). |
| **`RLS` (`FORCE RLS`)** | Row-Level Security | A PostgreSQL database padlock on every table row: Company A's database queries can **never** see Company B's rows—not even by accidental software bug. |
| **`Transactional Outbox`** | Atomic DB + Event Pattern | Saves database data and an outgoing Kafka/Redpanda event *in the exact same database transaction* so half-saved ghost events can never happen. |
| **`WORM`** | Write-Once-Read-Many | Tamper-proof digital vault (`S3 Object Lock` / `GCS Bucket Lock`). Once an audit record or metric snapshot is locked in WORM with a `SHA-256` fingerprint, nobody can silently rewrite history. |
| **`JWS` (`RS256`)** | JSON Web Signature | A digitally sealed envelope or execution pass signed using FIPS-grade RSA keys (`KMS`) + canonical JSON (`RFC 8785`) so altering 1 character invalidates the seal. |
| **`Temporal`** | Durable Workflow Engine | Crash-proof step coordinator for multi-step recovery actions (`S11`): if the recovery server crashes halfway through step 3 of 5, Temporal remembers exactly where it stopped or automatically runs **Undo (`compensate`)** steps in reverse. |
| **`OSCAL`** | Open Security Controls Assessment Language (`v1.1.2`) | Machine-readable government/enterprise compliance report format exported by `S14` for external auditors (`FedRAMP`, `SOC 2`, `DORA`, `HIPAA`, etc.). |
| **`OTel`** | OpenTelemetry | Industry-standard pipeline collecting app traces, metrics, and logs (`:4317`/`4318`) without vendor lock-in. |
| **`PITR`** | Point-In-Time Recovery | Continuous PostgreSQL backup + transaction log archiving (`infra/scripts/backup-and-pitr.sh`, `verify-pitr-restore.sh`) proving clean database restoration inside the 4-hour `RTO`. |
| **`Ray` + `Keras 3`** | Distributed ML Runtime | Python sidecar (`services/ml-trainer`, port `8094`) that trains **shadow-only** outage risk forecasts. |

### B. UACRF Internal Service & Module Codes (`S01`–`S14`, `EDGE01`, `UX01`)
Think of UACRF's `5` Java runtime services (Spring Modulith `control-core` hosting `9` core governance capabilities + unified `edge-gateway` + `3` isolated trust pods, with `3` shared libraries = `8` Maven child modules + `1` optional `ml-trainer` Python sidecar) as an air-traffic tower team:

| Code | Service Name & Port | Everyday Tower Job |
|---|---|---|
| **`EDGE01` / `UX01`** | `edge-gateway` (`:8080`) | **Unified Front Security Gate & Operator Glass Dashboard** — Combines API Bearer JWT validation (`@Order(1)`) and cross-tenant guards (`403`) with the OIDC PKCE web portal (`@Order(2)`, `32` routes across `27` views including `/` Value Coverage & live telemetry-grounded Closed-Loop Sector Map, `/help` Guided Playbook, `/setup` Onboarding Wizard, `/journeys/:id`, `/settings/billing`, `/settings/admin-suite`, & Environment Switcher) cleanly in one container. |
| **`S01`** | `control-core` `identity` (`:8082`) | **Security Desk & Delegation** — Roles, two-person delegation requests, break-glass user directory. |
| **`S02`** | `control-core` `catalog` (`:8082`) | **Master Directory** — Services, Customer Journeys (`/journeys/:id` + `GET /v1/customer-journeys/rollups`), AI workloads, compute cluster mappings, and **6 Critical Sector Profiles**. |
| **`S03`** | `discovery-service` (`:8084`) | **Cloud Scanners** — Read-only connectors pulling assets & live metrics from `AWS`, `GCP`, `Azure`, `OCI`, `OTel`, and Prom/Datadog/PagerDuty/Traversal webhooks, while scrubbing personal info (`PII`/`PHI`). |
| **`S04`** | `control-core` `evidence` (`:8082`) | **Truth Vault** — Stamps telemetry freshness (`FRESH` / `STALE` / `UNKNOWN`), stores signed WORM evidence, blocks synthetic/guessed data (`422`). |
| **`S05`** | `control-core` `objectives` (`:8082`) | **SLO Scoreboard** — Imports reliability targets (`SLIs`/`SLOs`), grounds production checks in `S04`, and runs core health rules (`GOV-TEL-001`, etc.). |
| **`S06`** | `control-core` `graph` (`:8082`) | **Live Mapmaker** — Sole authorized writer to `Neo4j` (`58` resource labels, `55` relationship types); tracks `graphRevision`, auto-heals drift (`GraphDriftReconciler`), and surfaces fan-in SPOFs (`GraphTopologyQuery`). |
| **`S07`** | `control-core` `assessment` (`:8082`) | **Blast-Radius Analyst** — Runs `P5` hidden shared-fate checks (automatically querying `S06` Neo4j fan-in SPOFs) and seals signed assessment envelopes (`P1`). |
| **`S08`** | `control-core` `knowledge` (`:8082`) | **Institutional Memory** — Stores post-incident lessons, runs `Learn -> Adapt` proposals (with dual approval), and triggers `ml-trainer` training runs. |
| **`S09`** | `advisory-service` (`:8092`) | **AI Briefing Room** — Grounds advisories in live `S04/S06/S07/S08` records, orchestrates multi-agent AI diagnosis (`P7` preserves blocking Critic warnings!), prompt-injection firewall (`422`), and tool budgets. |
| **`S10`** | `control-core` `policy` (`:8082`) | **Compliance Gatekeeper** — Queries `OPA`, enforces two-person approvals (`P2`), rejects stale approvals if topology widened (`409 WIDENING`), mints single-use recovery tokens (`P3`), and logs Break-Glass overrides. |
| **`S11`** | `recovery-service` (`:8090`) | **Emergency Crew** — Runs Temporal workflows (`TemporalRecoveryRunner` -> `P6`), validates **8 layers** (`Infra -> K8s -> App -> Data -> Security -> AI -> SLO -> Synthetic Journey Probe`), and auto-undoes on any failure. |
| **`S12`/`S13`** | `control-core` `knowledge` (`:8082`) | **Math & Forecast Lab** — Computes shadow risk math (`S12`), runs quantitative fault experiments (`S13`), and auto-demotes drifting ML models (`driftScore > 0.15`). |
| **`S14`** | `control-core` `reporting` (`:8082`) | **Auditor & Commercial Office** — Exports compliance bundles (`OSCAL 1.1.2` across `13` regulations), webhook deliveries, automatic `MeteringRecorder` billing (`SKU-*`, Stripe/ERP sync), 6-role RACI engagements, and time-limited auditor Assurance Rooms. |
| **`ml-trainer`** | Python Sidecar (`:8094`) | **Optional ML Engine** — PyTorch/Keras 3 + Ray forecasting worker (disabled by default in prod until live feature dataset is explicitly enabled). |

### C. Quick Glance at UACRF's 7 Technical Guarantees (`P1`–`P7`)
You will learn how each one works in Modules `02`–`04`; keep this one-line map handy:
- **`P1` (`Sealed Envelopes`):** Digital tamper-proof seals around assessments so numbers cannot be secretly edited later.
- **`P2` (`Delta Invalidation`):** If the cloud map widens while humans are reviewing an approval, UACRF cancels the old approval (`409`) so nobody approves against outdated facts.
- **`P3` (`Single-Use Bounded Token`):** An execution pass valid only for **one specific target, one action, one expiry window, and one use** (anti-replay).
- **`P4` (`Semantic Trace Envelope`):** End-to-end cryptographic thread linking *which telemetry -> which map revision -> which policy -> which action*.
- **`P5` (`Cross-Domain Path Independence`):** Detects fake redundancy where two cloud paths share a hidden single point of failure (`IdP`, `KMS`, `DNS`, or upstream AI API).
- **`P6` (`8-Layer Post-Action Validation`):** Proves every layer from cloud hardware up to a real Checkout probe works after recovery—or rolls back automatically.
- **`P7` (`Non-Majority Critic Dissent`):** Even if 5 optimistic AI agents vote "restart now", 1 Critic objection warning stays blocking and visible.

### D. Commercial & Billing Codes (`SKU-*`, `MTR-*`, `ED-*`)
Think of these three code families as **What you buy**, **How much you used**, and **Where it runs**:

| Code Prefix | Full Name | Plain-English Meaning | Examples |
|---|---|---|---|
| **`SKU-*`** | **Stock Keeping Unit** *(Product Package)* | A standard commerce/SaaS term for a distinct sellable product package or add-on line item with its own price on an order form or invoice. | `SKU-ASSESS`, `SKU-CONTROL`, `SKU-RECOVER`, `SKU-EVIDENCE`, `SKU-ADAPTIVE`, `SKU-ENTERPRISE`, `SKU-SERVICES` |
| **`MTR-*`** | **Metering Unit** *(Usage Overage)* | A countable resource dimension tracked by `S14` that adds metered line items to monthly or annual invoices. | `MTR-SVC` (protected services), `MTR-CON` (cloud connectors), `MTR-ASS` (assessments), `MTR-WFL` (recoveries) |
| **`ED-*`** | **Deployment Edition** *(Hosting Model)* | Where UACRF runs and how strongly infrastructure is isolated for compliance or residency. | `ED-SAAS-MT` (multi-tenant SaaS), `ED-SAAS-DED` (single-tenant SaaS), `ED-CUST-CLOUD` (customer VPC), `ED-REG-BOUNDARY` (FIPS enclave) |

---

## 6. Level 0 Self-Check Quiz (Zero Prerequisites Needed!)

Test your baseline understanding before moving to Module 1:

1. **Q1:** Why does UACRF use **both** `PostgreSQL` and `Neo4j` instead of just one database?
2. **Q2:** A monitoring agent disconnects at 2:10 AM. Should a resilient platform show the last green measurement from 2:05 AM or mark the state `UNKNOWN`? Why?
3. **Q3:** What is the difference between **Advice** (for example, an AI diagnostic bot or cached diagram) and **Authority** in UACRF?
4. **Q4:** If an error log shows `HTTP 409 WIDENING` during a recovery approval, what actually happened in plain English?
5. **Q5:** What is the difference between **`RTO`** and **`RPO`**?

<details>
<summary><strong>Click to reveal Module 0 Answer Key</strong></summary>

1. **A1:** `PostgreSQL` excels at tabular records with strict row locks (`FORCE RLS`) like approvals, audits, and policies. `Neo4j` excels at tracing multi-hop dependency webs (`Phone -> Checkout -> Database -> KMS`) to compute outage blast radius fast.
2. **A2:** It must immediately mark the state **`UNKNOWN` (zero-assumption)**. Showing an old green number hides an active outage from operators and could trick automation into acting safely when reality is broken.
3. **A3:** **Advice** can suggest a cause or improvement, but holds zero permission to touch infrastructure. **Authority** belongs only to deterministic policy rules (`OPA`), verified evidence (`WORM`), and authorized human approvals (`Two-Person Custody`) producing a single-use signed token.
4. **A4:** Between the time the fix was proposed and the time someone clicked Approve, the underlying cloud topology grew wider (`graphRevision` increased with new shared dependencies). Rather than apply an outdated plan to a bigger blast radius, UACRF safely rejected (`409 Conflict`) the stale approval and requested a fresh review.
5. **A5:** **`RTO`** (Recovery Time Objective) is **how fast** you must recover after an outage (a forward clock, e.g., within 4 hours). **`RPO`** (Recovery Point Objective) is **how much recent data** you can afford to lose looking backward from the crash (e.g., last 5 minutes).

</details>

---

**Ready to continue?** Proceed to **[Module 1: Foundations & Why UACRF Exists](01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md)**.
