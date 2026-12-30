# Module 4 — Deep Dive: AI Safety, Shadow Math, Adaptation, Assurance & Lab (`S08`–`UX01`)

> **Navigation:** [Syllabus](README.md) · [<- Module 3: Control, Policy & Recovery](03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md) · **Module 4: AI Safety, Assurance & Lab** · [Next -> Module 5: Expert Mastery & Operations](05_EXPERT_PRODUCTION_ARCHITECTURE_OPERATIONS_AND_MASTERY.md)
>
> **Level:** `Level 3 — AI Governance, Learning & Compliance Proof` · **Time:** `60 minutes` · **Prerequisites:** [Module 3](03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md)

> **What Happens Here:** You will see how UACRF uses **multi-agent AI without losing safety** (`S09`), turns outages into dual-approved operational improvements (`S08/S12/S13`), delivers **audit-ready compliance & commercial isolation** (`S14`), locks down the web UI (`EDGE01` + `UX01`), and lets you run a full **Visual + CLI Hands-On Lab**.

---

## 1. Safe Multi-Agent AI Triage (`S09`)

**Code:** `services/advisory-service` (`:8092`) · **Schema:** `advisory.*` · **UI:** `/advisory`, `/orchestration`

### The Groupthink & Security Traps
Suppose you launch three AI agents during an outage: two eager scaling agents say *"Scale up database replicas now!"* while one security Critic warns *"Wait—this looks like a credential-stuffing attack; scaling just feeds the attacker!"*  
Under naive majority voting (`2 vs 1`), the Critic loses and gets silenced.

`S09` prevents both security leaks and AI groupthink:

1. **Live Context Grounding (`AdvisoryContextGroundingService`):** Before drafting, `S09` pulls live read-only context across **S04 Evidence** (`/v1/evidence/packages`), **S06 Graph** (pinned revision + edges), **S07 Assessment** (`P5` `NOT_INDEPENDENT` SPOFs), and **S08 Knowledge** (approved runbooks), failing safe per `ADR-002` whenever any feed is unreachable.
2. **Bounded 3-Role Coordinator Pipeline (`POST /v1/advisory/runs/coordinated`):** Runs a fixed, non-looping fan-out (**`EVIDENCE_READER`** -> **`RECOVERY_PLANNER`** -> **`ADVERSARIAL_CRITIC`**) backed by SHA-256 step checkpoints in `OrchestrationRunService` (`V4` persistence on `advisory.advisory_finding`).
3. **Six-Mode Sandboxed Gateway (`EnterpriseLlmGateway`):** Supports `DETERMINISTIC` (offline CI/test mode), `OPENAI`, `AMAZON_BEDROCK`, `AZURE_OPENAI`, `GOOGLE_VERTEX` (via `GcpVertexCredentialResolver`), and `OCI_GENAI`. Every outbound call runs **PII prompt scrubbing** and **SSRF endpoint checks** first, while adversarial prompt injection attempts trigger an immediate `422` firewall block.
4. **Permutation-Invariant Dissent Arbiter (`DeterministicArbiter` — Patent 7):**
   - Ranks recommendations deterministically so shuffling agent reply order never changes outcomes.
   - **Never uses blind majority vote to delete a Critic block**—blocking Critic dissent stays surfaced prominently in `advisory.advisory_finding` and the UI (`/advisory`)!
5. **Full Orchestration Ledger (`OrchestrationRunService`):** Records prompts, tool steps, and decisions into `advisory.orchestration_run` and `advisory.orchestration_event` (`/orchestration`) so engineering teams can replay and audit AI reasoning later.

---

## 2. Learning, `Learn -> Adapt`, Model Cards & Shadow Math (`S08 / S12 / S13`)

**Code:** `services/control-core` (`knowledge` module, `:8082`) · **Schema:** `knowledge.*` · **UI:** `/knowledge`, `/experiments`, `/models`

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    Incident["Verified Incident Receipt"] --> Learning["FR-LRN-002 Learning Item\nPending Review"]
    Learning -->|"Approved"| KB["knowledge.knowledge_article\nPlaybook & Article"]
    Learning -->|"Needs Proof"| Exp["Guarded Experiment\nBounded Blast Radius"]
    KB -->|"Learn -> Adapt"| Adapt["AdaptationLifecycleService\nPOLICY_THRESHOLD / RUNBOOK / FAULT_DRILL\n(2-Person Approved -> /knowledge)"]
    Shadow["QuantitativeShadowEngine\nr(t+1), S(t), RCI(t)"] -.->|"Shadow Insight Only"| Advisory["Operators & Trend Charts"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    class Incident,KB,Adapt coreStyle;
    class Learning,Shadow,Exp advisoryStyle;
```

- **Closed-Loop Learning (`KnowledgeGovernanceService`, `FR-LRN-002`):** Post-incident lessons enter `knowledge.learning_item` and must clear structured governance checks before promoting into `knowledge.knowledge_article`.
- **`Learn -> Adapt` Completion (`AdaptationLifecycleService`):** Real incidents shouldn't stop at a passive PDF post-mortem. Operators propose concrete system improvements—either a **`POLICY_THRESHOLD`**, **`RUNBOOK`**, or **`FAULT_DRILL`**—into `knowledge.adaptation_proposal` (`PROPOSED`). Strict separation of duties enforces **`SELF_APPROVAL_FORBIDDEN` (HTTP `403`)** if the proposer tries to approve their own adaptation!
- **Guarded Experiments & Model Cards (`MlPromotionService`):** Tracks chaos/resilience hypotheses (`knowledge.resilience_experiment` at `/experiments`), governs ML/AI lifecycle transparency in `knowledge.ai_model_card` (`/models`), and runs automatic drift-triggered demotion (`evaluateDriftAndAutoDemote`) back to `SHADOW` whenever **`driftScore > 0.15`**.
- **Optional Toggle-Gated Keras 3 + Ray Anomaly Pipeline (`services/ml-trainer` + `MlTrainingOrchestrationService`):** A separate Python `3.12` build (`keras>=3.15.1` + `ray[data,train,tune,serve]>=2.60.0`) disabled by default (`UACRF_ML_TRAINING_ENABLED=false` + per-tenant toggle). When enabled via `/models` (and `docker compose --profile ml-training up -d`), **Ray Data** preprocesses and shards verified telemetry (`telemetry.verified_feature_window`), **Ray Tune** optimizes learning rate and width, **Ray Train** trains calibrated Keras 3 outage forecasters (registering into `SHADOW`), and **Ray Serve** serves live non-authoritative `SHADOW` inference behind `/v1/models/shadow-predict`.
- **Quantitative Resilience Shadow Engine (`QuantitativeShadowEngine`):** Implements the **fixed-parameter Paper Section 10.5 ablation simulator** (`r(t+1)`, `S(t)`, `RCI(t)`, `ER(t)`, CSV export via `/v1/quantitative/benchmarks*`, tagged `SHADOW_NON_AUTHORITATIVE` per `ADR-002`). It proves mathematical paper reproducibility in `/knowledge` rather than ingesting live tenant telemetry (real fault verification runs via `infra/chaos/` Chaos Toolkit & live Core `S05` evaluations).

---

## 3. Metering, Commercial Lifecycle, Webhooks & OSCAL (`S14`)

**Code:** `services/control-core` (`:8082`, `reporting` module) · **Schema:** `reporting.*` · **UI:** `/assurance`, `/settings/webhooks`, `/settings/billing`, `/settings/admin-suite`

| Feature | Implementation Class & Route | Plain-English Benefit |
|---|---|---|
| **Billing-Outage Isolation** | `CommercialFinOpsService` (`/v1/reporting/billing-isolation`, `/v1/reporting/metering`, `/v1/reporting/finops`) | Proves that if billing/FinOps stops responding, live incident control (`S05`/`S10`/`S11`) **never degrades or pauses** |
| **6-Role RACI Lifecycle & ERP Export** | `CommercialLifecycleService` (`/v1/reporting/engagements*`, `/v1/reporting/erp-export`) | Guides enterprise pilots (`reporting.commercial_pilot`) through scoped commercial stages and exports clean CSV/JSON ERP feeds |
| **Signed CloudEvents Webhooks** | `WebhookSubscriptionService` & `WebhookDeliveryDispatcher` (`/v1/reporting/webhooks*`) | Sends **CloudEvents v1.0** signed with **HMAC-SHA256** and verified against SSRF before leaving the cluster |
| **OSCAL `1.1.2` SSP** | `CommercialLifecycleService` (`/v1/reporting/oscal-ssp`) | Exports machine-readable NIST OSCAL `1.1.2` System Security Plan artifacts straight from live control metadata |
| **Watermarked Assurance Rooms** | `ComplianceAssuranceService` (`/v1/reporting/crosswalk`, `/v1/assurance-rooms*`) | Lets external auditors inspect scoped compliance crosswalks (`13` regulations) and cryptographic receipts under watermarked, time-bound access |

---

## 4. Zero-Trust Edge Gateway & Web Portal (`EDGE01` & `UX01`)

- **Unified `edge-gateway` (`:8080`, `EdgeSecurityConfig` + `EdgeProxyController` + `PortalController` + `PortalApiController`):** Pairs `@Order(1)` stateless OAuth2 Bearer JWT validation and hardened API headers on `/v1/**` with `@Order(2)` Keycloak/IdP OAuth2 PKCE + XOR SPA CSRF + RP-initiated OIDC Sign Out (`POST /logout` with `X-XSRF-TOKEN` clearing `JSESSIONID` and terminating Keycloak SSO via `OidcRpLogoutSuccessHandler`) serving the air-gapped **React 19 + TypeScript + Tailwind CSS v4 + React Flow (`@xyflow/react`)** SPA (`32` registered routes across `27` views including `/help`, `/api/bootstrap`, `/api/pages/{page}`, `/api/v1/**`, topbar **Environment Switcher** [`SANDBOX` <-> `LIVE`, persisted across OIDC sessions], topbar **Sign Out**, `/setup` **Purge Sandbox** on non-production workspaces, and live **`/events/stream` SSE** updates) cleanly in-process. Verified end-to-end across all personas (including WCAG 2.2 AA accessibility) by [`infra/e2e/tests/uacrf-portal.spec.ts`](../../infra/e2e/tests/uacrf-portal.spec.ts) and [`infra/e2e/tests/all-personas.spec.ts`](../../infra/e2e/tests/all-personas.spec.ts).

---

## 5. Dual-Path Hands-On End-to-End Lab (Visual UI + Terminal CLI)

Run either Path A (visual browser click-through, ideal for Novices/Operators) or Path B (CLI verification, ideal for Engineers/Auditors)—or both!

### Step 0 — Boot Full Stack & Chaos Workbench (`--profile uacrf`)
*(For local/non-prod practice; production Helm deployments in `infra/helm/uacrf` do not include `chaos-workbench`.)*
```bash
docker compose --profile uacrf up -d --build
docker compose --profile uacrf ps
```

### Path A — Visual Browser Lab (No Coding Required)
1. **Open Both Consoles Side by Side:**
   - **Chaos Workbench (`:8490`):** [http://127.0.0.1:8490/](http://127.0.0.1:8490/) *(verify indicator shows Live UACRF mode targeting `:8080`; click topbar **Quick Guide** anytime for step-by-step nonprod instructions)*
   - **Operator Portal (`EDGE01` / `UX01` `:8080`):** [http://127.0.0.1:8080/](http://127.0.0.1:8080/)
2. **Load a Multi-Cloud Store / Terraform Lab & Stream Live Telemetry:** Use **Open Chaos Sandbox (:8490)** from **`/setup`** or **`/experiments`** (protected by `NONPROD_ONLY_GUARD` against Production boundaries) and click **`Terraform 4-Cloud Complex Lab`** (`tf-lab-all` — `19` nodes across AWS, GCP, Azure, and OCI including normalized AI agents, `USES_MODEL` edges, AI dependency proofs, and `SHADOW` model cards), customize clouds & `Shared KMS/IdP/DNS` SPOFs, or stay inside clean UACRF `/setup` and `/services#promotion-inbox` to onboard real read-only cloud accounts and link each service to **`/journeys`**. Then toggle **Enable Live Telemetry Stream** (or **Emit 1 Tick Now**) on `:8490` to send realistic time-varying waveforms across all `12` supported UACRF ingestion surfaces (`AWS`, `GCP`, `Azure`, `OCI`, Inventory, Correlation Dedup, `OTel OTLP`, `Prometheus SLI`, `Datadog`, `PagerDuty v3`, `Traversal AI-SRE`, and full-fleet `S05` Control evaluations across up to `24` targets per tick) into the filterable `25`-row `/settings/connections` feed and `/control`.
3. **Inspect Overview Safety Guarantees, Fleet Heatmap, Trigger Fault & CI/ChatOps Controls:**
   - Open **`/` (Overview)** to see normalized multi-cloud feeds, AI fallback & `SHADOW` counts, `P5` shared-fate domain blockers (`KMS_KEY`, `IDP`, `DNS`), active **Advice != Authority** guardrails, and the live-grounded **Interactive Closed-Loop Architecture & Critical Sector Map** (`OperatingLandscapeMap`, reflecting real connection counts, risk posture, OPA enforcement, S11 recovery state, learning/adaptation queue, and the bound tenant sector profile across all onboarded workspaces). For the full node-by-node pill and backend signal contract (e.g., why Stage `02` displays **`1 Assessment`** before path certification in `/dependencies` turns it into **`Certified`** or **`SPOF Blocked`**), see [03_GOVERNANCE_RECOVERY_AI_AND_EDGE_S08_TO_UX01.md — Live Signal Contract](../javadoc/03_GOVERNANCE_RECOVERY_AI_AND_EDGE_S08_TO_UX01.md#live-signal-contract-portalapicontrollerbuildoverview-to-operatinglandscapemaptsx). Use the topbar **Quick Guide** button on any screen for novice step-by-step hints.
   - Open **`/dependencies`**, **`/agents`**, and **`/ai-dependencies`** to trace `AIModel` nodes alongside shared infrastructure in one unified topology, while auditing empirical endpoint and deterministic fallback qualification.
   - Open **`/control`** to view the **Multi-Service Fleet & Journey Portfolio Heatmap**: click any tile or **Focus** on a service row (`NORMAL`, `AT RISK`, or `UNKNOWN`) to pre-fill live SLI metrics, inspect its Section 8 rule breakdown (`triggeredRules`), or trigger a Core SLO evaluation (`/control/evaluate`).
   - Use **Propose Bounded Recovery** on **`/control`** → two-person review (`Approve` then `Mint JWS Auth` -> `JWS Minted` + optional `Simulate P2 Widening (409)`) on **`/control/approvals`** → inspect enriched summary/route/blast details, the **8-layer P6 pre-flight gate**, single-use JWS `CONSUMED`/`EXPIRED` tracking, and the live S05 health check banner beside **`Confirm & Verify`** on **`/recover`**.
   - Open **`/settings/access`** to issue tokenized teammate or external-auditor invites, and **`/settings/webhooks`** to test PagerDuty/Incident Freeze blocks and the **Shift-Left CI/CD SPOF Gate** ([uacrf-ci-gate.sh](../../infra/scripts/uacrf-ci-gate.sh)).
   - Click **`Test Prompt Injection Payload`**, **`OPA Gate Outage`**, **`Post-Recovery Probe Failure`**, or **`Telemetry Blackout`** in Chaos Workbench -> Inspect **`/advisory`** (blocked attack + Critic dissent preserved) and confirm operational fault drills preserve your active multi-cloud topology.
   - Slide **`Model Drift Score`** above **`0.15`** (or select the `AI Model Drift & Adversarial Triage` simulator waveform) -> Watch **`AI Safety & Drift Guard`** flip to **`DEMOTED TO SHADOW`** and verify **`/models`**.
4. **Close the Governance Loop:** Inspect **`/knowledge`** (`Learn -> Adapt` proposal submission, peer approve/reject, and closure with SHA-256 verification digest), inspect **`/evidence`** item-level qualification, and open **`/assurance`** (13-framework / 15-control crosswalk + `OSCAL 1.1.2` SSP download) plus **`/help`** (`Chaos Workbench :8490` recipe).

### Path B — CLI & Test Verification Lab

1. **Compile All 9 Maven Modules (`Java 25`)** *(parent POM + `3` shared libs + `1` Spring Modulith core + `3` isolated trust services + unified `edge-gateway` [`EDGE01` + `UX01`])*:
   ```bash
   docker run --rm -v "$(pwd)":/workspace -w /workspace \
     maven:3.9-eclipse-temurin-25 mvn -B -T 1C test-compile
   ```
2. **Run Pure Crypto & Contract Unit Tests (No Containers Needed):**
   ```bash
   docker run --rm -v "$(pwd)":/workspace -w /workspace \
     maven:3.9-eclipse-temurin-25 mvn -B -pl libs/uacrf-contracts,libs/uacrf-crypto test
   ```
3. **Run All 12 Chaos Toolkit Multi-Layer Experiments *(Nonproduction Only)* & Generate Executive Scorecard:**
   ```bash
   python3 -m venv infra/chaos/.venv
   infra/chaos/.venv/bin/pip install -r infra/chaos/requirements.txt
   infra/chaos/.venv/bin/python infra/chaos/run_sandbox.py --case-study all
   # Open: infra/chaos/artifacts/scorecard.html
   ```
4. **Inspect Backing Infrastructure Directly:**
   - Neo4j Browser (`http://localhost:7474`) with `58`-label ontology constraints applied
   - Keycloak Admin (`http://localhost:8180`) with `uacrf-realm.json`
   - OPA Policies (`http://localhost:8181`) serving [`policies/baseline.rego`](../../policies/baseline.rego)
   - Recovery Execution Ledger (`http://localhost:8080/recover`) backed by Temporal gRPC (`localhost:7233`)

---

## 6. Module 4 Self-Check Quiz

Test your understanding before checking the answer key below:

1. **Q1:** Why must all modules and trust services read and write Neo4j **only** through `S06` (`control-core` `graph` module)?
2. **Q2:** A recovery proposal was approved at `graphRevision = 12`. Before execution, a new external AI agent connects to the target database (`graphRevision = 13`). What does `S10`'s `MaterialGraphDeltaClassifier` do?
3. **Q3:** How many layers does `CrossLayerValidator` (`S11`) verify after executing a recovery step, and what happens if Layer 7 (`SLO`) passes while Layer 8 (`Synthetic Customer Journey Probe`) fails?
4. **Q4:** In `S09`, two LLM agents recommend restarting a database immediately, while one Critic agent issues a blocking security warning. Can majority voting hide the warning?
5. **Q5:** What two independent gates must *both* be true before `S11` executes a live cloud mutation instead of `DRY_RUN_SIMULATED`, and what happens in `S08` if an ML forecaster drifts above `0.15`?

<details>
<summary><strong>Click to reveal Module 4 Answer Key</strong></summary>

1. **A1:** `Neo4jGraphGateway` is the sole authorized Neo4j writer so every label/edge is checked against `Neo4jOntology` (`58` nodes / `55` relationships + zero PII properties), stamped with an ascending `graphRevision`, and protected against silent tampering by `GraphDriftReconciler` (`PROJECTED` vs `DRIFTED`).
2. **A2:** It classifies the change as `WIDENING` (material blast-radius growth), **invalidates the stale approval** (HTTP `409`), and forces fresh policy + human re-evaluation before minting any execution token.
3. **A3:** It validates **all 8 layers** (`Infra -> Platform -> App -> Data -> Security -> AI -> SLO -> Synthetic Customer Journey Probe`). If *any* layer fails—including Layer 8—Temporal automatically triggers `compensate()` to roll back the change.
4. **A4:** **No.** `DeterministicArbiter` (Patent 7) is permutation-invariant and **non-majority**: it guarantees blocking Critic dissent remains intact regardless of how many optimistic agents vote otherwise.
5. **A5:** Both the tenant's `liveModeEnabled` policy (`recovery.live_execution_policy`) **and** dedicated `NFR-SEC-003` recovery credentials (separate from read-only discovery keys) must be configured—while the kill switch stays off and the single-use `BoundedRecoveryAuthorization` JWS nonce hasn't been consumed. In `S08`, `MlPromotionService` automatically demotes any forecaster whose `driftScore > 0.15` back to `SHADOW`.

</details>

---

**Ready for Production Mastery?** Advance to **[Module 5: Expert Mastery — Production Helm, Rego, Multi-Cloud & Incident Playbooks](05_EXPERT_PRODUCTION_ARCHITECTURE_OPERATIONS_AND_MASTERY.md)**.
