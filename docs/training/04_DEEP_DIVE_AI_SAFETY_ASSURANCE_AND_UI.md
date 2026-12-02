# Module 4 — Deep Dive: AI Safety, Shadow Math, Assurance, UI & Lab (`S08`–`UX01`)

> **What Happens Here:** In the final module, you will see how UACRF uses **multi-agent AI without losing safety** (`S09`), turns outages into verified institutional memory (`S08/S12/S13`), delivers **audit-ready compliance & commercial isolation** (`S14`), locks down the web UI (`EDGE01` + `UX01`), and runs real verification checks locally.

---

## 1. Safe Multi-Agent AI Triage (`S09`)

**Code:** `services/advisory-service` (`:8092`) · **Schema:** `advisory.*`

### The Groupthink & Security Traps
Suppose you launch three AI agents during an outage: two eager scaling agents say *"Scale up database replicas now!"* while one security Critic warns *"Wait—this looks like a credential-stuffing attack; scaling just feeds the attacker!"*  
Under naive majority voting (`2 vs 1`), the Critic loses and gets silenced.

`S09` prevents both security leaks and AI groupthink:

1. **Five-Mode Sandboxed Gateway (`EnterpriseLlmGateway`):** Supports `DETERMINISTIC` (offline CI/test mode), `OPENAI`, `AMAZON_BEDROCK`, `AZURE_OPENAI`, `GOOGLE_VERTEX` (via `GcpVertexCredentialResolver`), and `OCI_GENAI`. Every outbound call runs **PII prompt scrubbing** and **SSRF endpoint checks** first.
2. **Permutation-Invariant Dissent Arbiter (`DeterministicArbiter` — Patent 7):**
   - Ranks recommendations deterministically so shuffling agent reply order never changes outcomes.
   - **Never uses blind majority vote to delete a Critic block**—blocking Critic dissent stays surfaced prominently in `advisory.advisory_finding` and the UI!
3. **Full Orchestration Ledger (`OrchestrationRunService`):** Records prompts, tool steps, and decisions into `advisory.orchestration_run` and `advisory.orchestration_event` so engineering teams can replay and audit AI reasoning later.

---

## 2. Learning, Experiments, Model Cards & Shadow Math (`S08 / S12 / S13`)

**Code:** `services/knowledge-service` (`:8091`) · **Schema:** `knowledge.*`

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    Incident["Verified Incident Receipt"] --> Learning["FR-LRN-002 Learning Item\nPending Review"]
    Learning -->|"Approved"| KB["knowledge.knowledge_article\nPlaybook & Article"]
    Learning -->|"Needs Proof"| Exp["Guarded Experiment\nBounded Blast Radius"]
    Shadow["QuantitativeShadowEngine\nr(t+1), S(t), RCI(t)"] -.->|"Shadow Insight Only"| Advisory["Operators & Trend Charts"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    class Incident,KB coreStyle;
    class Learning,Shadow advisoryStyle;
```

- **Closed-Loop Learning (`KnowledgeGovernanceService`, `FR-LRN-002`):** Post-incident lessons enter `knowledge.learning_item` and must clear structured governance checks before promoting into `knowledge.knowledge_article`.
- **Guarded Experiments & Model Cards (`MlPromotionService`):** Tracks chaos/resilience hypotheses (`knowledge.resilience_experiment`), governs ML/AI lifecycle transparency in `knowledge.ai_model_card`, and runs automatic drift-triggered demotion (`evaluateDriftAndAutoDemote`) back to `SHADOW` when `driftScore > 0.15`.
- **Optional Toggle-Gated Keras 3 + Ray Anomaly Pipeline (`services/ml-trainer` + `MlTrainingOrchestrationService`):** A separate Python `3.12` build (`keras>=3.15.1` + `ray[data,train,tune,serve]>=2.60.0`) disabled by default (`UACRF_ML_TRAINING_ENABLED=false` + per-tenant toggle). When enabled via `/models` (and `docker compose --profile ml-training up -d`), **Ray Data** preprocesses and shards telemetry, **Ray Tune** optimizes learning rate and width, **Ray Train** trains calibrated Keras 3 outage forecasters (registering into `SHADOW`), and **Ray Serve** serves live non-authoritative `SHADOW` inference behind `/v1/models/shadow-predict`.
- **Quantitative Resilience Shadow Engine (`QuantitativeShadowEngine`):** Computes step transition predictions `r(t+1)`, survival metric `S(t)`, and Resilience Capability Index `RCI(t)` alongside CSV benchmark exports (`/v1/quantitative/benchmarks*`). Because it runs strictly in **shadow mode (`ADR-002`)**, predictive math informs trends without ever overriding deterministic `S05` core stoplights.

---

## 3. Metering, Commercial Lifecycle, Webhooks & OSCAL (`S14`)

**Code:** `services/reporting-service` (`:8093`) · **Schema:** `reporting.*`

| Feature | Implementation Class & Route | Plain-English Benefit |
|---|---|---|
| **Billing-Outage Isolation** | `CommercialFinOpsService` (`/v1/reporting/billing-isolation`, `/v1/reporting/metering`, `/v1/reporting/finops`) | Proves that if billing/FinOps stops responding, live incident control (`S05`/`S10`/`S11`) **never degrades or pauses** |
| **6-Role RACI Lifecycle & ERP Export** | `CommercialLifecycleService` (`/v1/reporting/engagements*`, `/v1/reporting/erp-export`) | Guides enterprise pilots (`reporting.commercial_pilot`) through scoped commercial stages and exports clean CSV/JSON ERP feeds |
| **Signed CloudEvents Webhooks** | `WebhookSubscriptionService` & `WebhookDeliveryDispatcher` (`/v1/reporting/webhooks*`) | Sends **CloudEvents v1.0** signed with **HMAC-SHA256** and verified against SSRF before leaving the cluster |
| **OSCAL `1.1.2` SSP** | `CommercialLifecycleService` (`/v1/reporting/oscal-ssp`) | Exports machine-readable NIST OSCAL `1.1.2` System Security Plan artifacts straight from live control metadata |
| **Watermarked Assurance Rooms** | `ComplianceAssuranceService` (`/v1/reporting/crosswalk`, `/v1/assurance-rooms*`) | Lets external auditors inspect scoped compliance crosswalks and cryptographic receipts under watermarked, time-bound access |

---

## 4. Zero-Trust Edge Gateway & Web Portal (`EDGE01` & `UX01`)

- **`edge-gateway` (`:8080`, `EdgeSecurityConfig` + `EdgeProxyController`):** Validates OAuth2 Bearer JWTs (issued by Keycloak `:8180` locally or enterprise IdPs), attaches hardened `CSP` + `Cache-Control: no-store` headers, and explicitly blocks public access to internal routes like `/v1/delegations/exchange`.
- **`experience-ui` (`:8081`, `PortalController` + `UacrfEdgeClient`):** Renders **27 Thymeleaf pages** (`overview.html`, `services.html`, `agents.html`, `ai-dependencies.html`, `journeys.html`, `assess.html`, `control.html`, `recover.html`, `advisory.html`, `orchestration.html`, `knowledge.html`, `experiments.html`, `models.html`, `assurance.html`, `access.html`, `connections.html`, `webhooks.html`, `admin-suite.html`, and more) plus live updates over **`/events/stream` (SSE)**. Verified end-to-end (including WCAG 2.2 AA accessibility) by [`infra/e2e/tests/uacrf-portal.spec.ts`](../../infra/e2e/tests/uacrf-portal.spec.ts).

---

## 5. Hands-On Verification Lab

Run these safe local commands from the repository root to verify the codebase yourself:

### Lab Step 1 — Compile All 18 Maven Modules (`Java 25`)
```bash
docker run --rm -v "$(pwd)":/workspace -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B -T 1C test-compile
```
Expected result: `BUILD SUCCESS` across parent POM + `3` shared libs + `14` services.

### Lab Step 2 — Run Pure Crypto & Contract Unit Tests (No Containers Needed)
```bash
docker run --rm -v "$(pwd)":/workspace -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B -pl libs/uacrf-contracts,libs/uacrf-crypto test
```
Inspect [`libs/uacrf-crypto/src/test`](../../libs/uacrf-crypto/src/test) and [`libs/uacrf-contracts/src/test`](../../libs/uacrf-contracts/src/test) to see RFC 8785 sealing, FIPS 3072-bit validation, Neo4j PII blocking, and cloud signer tests pass.

### Lab Step 3 — Boot Backing Infrastructure Locally
```bash
docker compose up -d postgres neo4j neo4j-init redpanda minio minio-init keycloak opa temporal otel-collector
docker compose ps
```
Then you can inspect:
- Neo4j Browser (`http://localhost:7474`) with constraints applied
- Keycloak Admin (`http://localhost:8180`) with `uacrf-realm.json` imported
- OPA Policies (`http://localhost:8181`) serving `./policies`

### Lab Step 4 — Boot Full Live UACRF Control Plane & Chaos Workbench (`--profile uacrf`)
*(For local/non-prod practice; production Helm deployments in `infra/helm/uacrf` do not include `chaos-workbench`.)*
```bash
docker compose --profile uacrf up -d --build
```
Then open:
- **Interactive Chaos Workbench (`Live UACRF` mode):** `http://127.0.0.1:8490/`
- **UACRF Operator Portal:** `http://127.0.0.1:8081/control` (inspect live risk evaluations, OPA proposals, and advisory findings submitted by the simulator)

---

## 6. Self-Check Mastery Quiz

Test your understanding before checking the answer key below:

1. **Q1:** Why must all services read and write Neo4j **only** through `S06` (`graph-service`)?
2. **Q2:** A recovery proposal was approved at `graphRevision = 12`. Before execution, a new external AI agent connects to the target database (`graphRevision = 13`). What does `S10`'s `MaterialGraphDeltaClassifier` do?
3. **Q3:** How many layers does `CrossLayerValidator` (`S11`) verify after executing a recovery step, and what happens if Layer 7 (`SLO`) passes while Layer 8 (`Synthetic Customer Journey Probe`) fails?
4. **Q4:** In `S09`, two LLM agents recommend restarting a database immediately, while one Critic agent issues a blocking security warning. Can majority voting hide the warning?
5. **Q5:** What two independent gates must *both* be true before `S11` executes a live cloud mutation instead of `DRY_RUN_SIMULATED`?

<details>
<summary><strong>Click to reveal Answer Key</strong></summary>

1. **A1:** `Neo4jGraphGateway` is the sole authorized Neo4j writer so every label/edge is checked against `Neo4jOntology` (`58` nodes / `55` relationships + zero PII properties), stamped with an ascending `graphRevision`, and protected against silent tampering by `GraphDriftReconciler` (`PROJECTED` vs `DRIFTED`).
2. **A2:** It classifies the change as `WIDENING` (material blast-radius growth), **invalidates the stale approval**, and forces fresh policy + human re-evaluation before minting any execution token.
3. **A3:** It validates **all 8 layers** (`Infra -> Platform -> App -> Data -> Security -> AI -> SLO -> Synthetic Customer Journey Probe`). If *any* layer fails—including Layer 8—Temporal automatically triggers `compensate()` to roll back the change.
4. **A4:** **No.** `DeterministicArbiter` (Patent 7) is permutation-invariant and **non-majority**: it guarantees blocking Critic dissent remains intact regardless of how many optimistic agents vote otherwise.
5. **A5:** The tenant's `liveModeEnabled` policy (`recovery.live_execution_policy`) must be active **and** dedicated `NFR-SEC-003` recovery credentials (separate from read-only discovery keys) must be configured—while the kill switch stays off and the single-use `BoundedRecoveryAuthorization` JWS nonce hasn't been consumed.

</details>
