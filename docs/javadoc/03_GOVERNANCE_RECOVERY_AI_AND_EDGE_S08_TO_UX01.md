# Part 3 — Governance, Recovery, AI, Commercial & Edge Services (`S08`–`UX01`)

> **Plain-English Summary:** Knowing something is broken is only half the battle. These services decide **what is allowed** (`S10`), execute **crash-proof recovery with automatic rollback** (`S11`), learn safely without poisoning production (`S08/S12/S13`), gather **multi-agent AI advice without letting AI hijack control** (`S09`), measure usage and compliance (`S14`), and expose a locked-down portal (`EDGE01` + `UX01`).

---

## 1. `S10` — `policy` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`policy` module) · **Package:** `io.uacrf.core.policy`  
**Core Concept:** *Deterministic policy gates, material delta checks, two-person approvals, and time-boxed emergency glass breaking.*

Before any automated recovery runs, three hard gates protect production:

1. **OPA Rego Policy Outcome (`PolicyEvaluator`)** classifies actions into `DENY`, `RECOMMEND`, `APPROVAL_REQUIRED`, or `PREAUTHORIZED` using `policies/baseline.rego` (`sectorMaxBlastRadius`, `graphReconciliationStatus`, `runbookCertified`, `requireDistinctApproval`), enforces `uacrf.policy.opa.strict-fail-closed=true` in production Helm (`openpolicyagent/opa:1.0.0` sidecar on `127.0.0.1:8181`), and records `evaluationEngine`, `policyVersion`, and SHA-256 `decisionInputDigest`.

2. **Material Graph Delta Check (Patent 2 — `MaterialGraphDeltaClassifier`)** compares the current Neo4j `graphRevision` against the revision captured when policy evaluated the proposal. Tiny unrelated changes (`IMMATERIAL`) are fine; anything expanding blast radius (`WIDENING`) forces re-evaluation and invalidates stale approvals.

3. **Human Two-Person Rule & Break-Glass (`PolicyAuthorityService`, `BreakGlassService`):**
   - `PolicyAuthorityService`: Rejects self-approval (`SELF_APPROVAL_FORBIDDEN`) and mints **Patent 3** RS256 single-use `BoundedRecoveryAuthorization` tokens with a unique `nonce`, short expiry, target/action-derived `validationPlanId`/`compensationPlanId`, and bounded caller overrides (`maximumTrafficPercentage`, `verificationPlanId`, `compensationPlanId`).
   - `BreakGlassService`: Emergency bypass requires MFA step-up authentication, strict expiry (`TTL <= 120m`), and triggers a mandatory post-incident review lock until reviewed.

### REST Routes & Flyway Schema (`policy.*`)
- **Controller (`PolicyController`):** `/v1/policy/status`, `/v1/policy/proposals*`, `/v1/policy/authorizations*`, `/v1/policy/break-glass`, `/v1/policy/ci-gate`, `/v1/policy/chatops/approve`
- **Tables:** `policy.recovery_proposal`, `policy.bounded_authorization`, `policy.break_glass_grant` (`V1__init_policy.sql`, `V2__enable_rls.sql`, `V3__break_glass_and_signed_reviews.sql`, `V4__opa_decision_audit.sql`)

---

## 2. `S11` — `recovery-service` (`:8090`)

**Module:** [`services/recovery-service`](../../services/recovery-service) · **Package:** `io.uacrf.recovery`  
**Core Concept:** *Durable crash-proof execution, single-use authorization nonces, and 8-layer post-action proof with automatic undo.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    participant S10 as "S10 policy (control-core)"
    participant WF as "Temporal RecoveryWorkflowImpl"
    participant Act as "RecoveryActivitiesImpl"
    participant DB as "recovery.consumed_nonce"
    participant Cloud as "Live / Dry-Run Adapter"
    participant Val as "CrossLayerValidator (8 Layers)"

    S10->>WF: Start workflow with signed BoundedRecoveryAuthorization
    WF->>Act: Check Kill Switch + Verify RS256 + Consume Nonce
    Act->>DB: INSERT nonce (unique constraint)
    alt Live Gate Closed ("default DRY_RUN_SIMULATED")
        Act->>Cloud: Simulate scoped dry-run step
    else Dual Live Gate Open ("liveModeEnabled + NFR-SEC-003 creds")
        Act->>Cloud: Execute bounded AWS/Azure/GCP/OCI action
    end
    WF->>Val: Run 8-layer DAG ("S03/S06/S05/S04/S10/S09 + Optional Synthetic Probe URL")
    alt Any layer fails
        WF->>Act: Trigger compensate(previousVersion / compPlanId) automatic rollback!
    else All 8 layers pass
        WF-->>S10: Mark execution SUCCEEDED + emit receipt
    end
```

### Key Classes
| Class | Responsibility |
|---|---|
| `RecoveryController` | Controls `/v1/recovery/kill-switch`, `/v1/recovery/live-mode`, `/v1/recovery/executions`, and HITL `/v1/recovery/executions/{id}/confirm-manual` |
| `RecoveryWorkflow` / `RecoveryWorkflowImpl` | **Temporal durable saga** preserving execution state across worker crashes and orchestrating automatic `compensate()` rollback on validation failure |
| `RecoveryActivities` / `RecoveryActivitiesImpl` | Executes signature/nonce checks (`recovery.consumed_nonce`), kill-switch enforcement, adapter dispatch, and compensation hooks |
| `ProviderActionAdapter` (SPI) | Implemented by `CloudComputeScalingAdapter`, `CloudTrafficFailoverAdapter`, and `KubernetesLocalRollbackAdapter` |
| `{Aws,Azure,Gcp,Oci}LiveRecoveryGateway` | Dual-gated real execution gateways. Default posture is **`DRY_RUN_SIMULATED`**; live mutation requires both an active tenant live-mode policy and dedicated **`NFR-SEC-003`** recovery credentials (isolated from read-only discovery keys) |
| `CrossLayerValidator` | **Patent 6:** Validates all **8 recovery layers** in dependency order: `Infra -> Platform -> App -> Data -> Security -> AI -> SLO -> Synthetic Customer Journey Probe`. Queries live read-only `S03` (`/v1/connections`), `S06` (`/v1/graph/reconcile`), `S05` (`/v1/control/evaluations`), `S04` (`/v1/evidence/packages`), `S10` (`/v1/policy/status`), `S09` (`/v1/advisory/config`), and optional `uacrf.recovery.validator.synthetic-probe-url` (`UACRF_SYNTHETIC_PROBE_URL`) while keeping `[PROPOSED HITL DRY-RUN PREVIEW]` diagnostics non-fabricated. |

### Flyway Database Schema (`recovery.*`)
- `recovery.kill_switch_state`, `recovery.consumed_nonce`, `recovery.recovery_execution`, `recovery.live_execution_policy` (+ RLS & Outbox)

---

## 3. `S08 / S12 / S13` — `knowledge` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`knowledge` module) · **Package:** `io.uacrf.core.knowledge`  
**Core Concept:** *Turn incidents into verified lessons, test changes via guarded experiments, govern AI models, and calculate quantitative risk in shadow mode.*

Why are `S08`, `S12`, and `S13` together here? They share the learning, experimentation, model-governance, and quantitative mathematics domain without holding runtime write authority over production workloads.

### Key Classes
| Class | Domain & Responsibility |
|---|---|
| `KnowledgeController` | Endpoints under `/v1/knowledge/articles*`, `/v1/learning/items*`, `/v1/adaptations*`, `/v1/experiments*`, `/v1/quantitative/benchmarks*`, `/v1/models*` |
| `KnowledgeGovernanceService` | Manages verified knowledge articles, **`FR-LRN-002` closed-loop learning promotions** (lessons from incidents must pass approval/verification before altering playbooks or recommendations), and guardrailed chaos ledger runs labeled `[Caller-Supplied Telemetry]` (separating caller metrics from live `infra/chaos/` fault injection) |
| `AdaptationLifecycleService` | Manages dual-approved post-incident improvements (`POLICY_THRESHOLD`, `RUNBOOK`, `FAULT_DRILL`) in `knowledge.adaptation_proposal` (`V5__adaptation_proposals.sql`), enforcing `reviewer != proposer` (`403 SELF_APPROVAL_FORBIDDEN`) |
| `MlPromotionService` | Manages resilience experiment runs, Model Card lifecycle governance, and **`FR-ADP-002` drift-triggered auto-demotion** (`evaluateDriftAndAutoDemote` reverts `BOUNDED_AUTOMATION` -> `SHADOW` if `driftScore > 0.15`) |
| `MlTrainingOrchestrationService` | Dual-gated coordinator (**both** `UACRF_ML_TRAINING_ENABLED=true` and per-tenant `knowledge.ml_training_policy` toggle required, defaulting to `DISABLED`) dispatching distributed training and `SHADOW` prediction queries to the separate Python **Keras 3 + Ray (Data / Tune / Train / Serve)** sidecar (`services/ml-trainer`, `:8094`) and auto-registering Model Cards in `SHADOW` |
| `QuantitativeShadowEngine` | Computes **non-authoritative quantitative resilience scores**—step transition predictions `r(t+1)`, survival metric `S(t)`, and Resilience Capability Index `RCI(t)`—plus CSV benchmark exports. Kept strictly in **shadow mode** (`ADR-002`) so probabilistic scores inform operators without overriding deterministic `CoreRuleEvaluator` gates |

### Flyway Database Schema (`knowledge.*`)
- `knowledge.knowledge_article`, `knowledge.learning_item`, `knowledge.resilience_experiment`, `knowledge.ai_model_card`, `knowledge.ml_training_policy`, `knowledge.ml_training_job`, `knowledge.adaptation_proposal` (`V1`–`V5` + RLS & Outbox)

---

## 4. `S09` — `advisory-service` (`:8092`)

**Module:** [`services/advisory-service`](../../services/advisory-service) · **Package:** `io.uacrf.advisory`  
**Core Concept:** *Helpful AI council with strict muzzle and Dissent Preservation (Patent 7 + ADR-002).*

### Why AI Agents Need Both Sandboxing and Anti-Groupthink
Large Language Models help triage root causes quickly, **but** they can hallucinate, accidentally leak PII to an external API, or fall victim to "majority voting" where 3 optimistic agents drown out 1 security critic who spotted a fatal flaw!

| Class | Responsibility |
|---|---|
| `AdvisoryController` | Exposes `/v1/advisory/*` (including `/v1/advisory/runs/coordinated`) and `/v1/orchestration-runs*` |
| `AdvisoryContextGroundingService` | Queries live read-only feeds across `S04` Evidence, `S06` Graph, `S07` Assessment SPOFs, and `S08` Knowledge Articles (short timeout with explicit `ADR-002` offline fallback) |
| `EnterpriseLlmGateway` | Connects safely to 6 modes (`DETERMINISTIC`, `OPENAI`, `AMAZON_BEDROCK`, `AZURE_OPENAI`, `GOOGLE_VERTEX`, `OCI_GENAI`) with role-specific bounded synthesis, outbound **SSRF URL checks**, and **PII prompt scrubbing**. Explicitly non-authoritative |
| `GcpVertexCredentialResolver` | Resolves scoped GCP Vertex AI credentials cleanly for `GOOGLE_VERTEX` advisory calls |
| `DeterministicArbiter` | **Patent 7:** **Permutation-invariant, non-majority arbitrator.** Produces identical rankings regardless of the order agent outputs arrive, and **never silences a blocking Critic dissent** under simple majority vote |
| `AdvisoryAgentService` & `OrchestrationRunService` | Runs both single-turn grounded drafts and bounded 3-role coordinated runs (`EVIDENCE_READER -> RECOVERY_PLANNER -> ADVERSARIAL_CRITIC`), logging step SHA-256 checkpoints and completion ledgers |

### Flyway Database Schema (`advisory.*`)
- `advisory.advisory_config`, `advisory.advisory_finding` (extended in `V4__coordinated_multi_agent_runs.sql` with `orchestration_run_id` and coordinated JSONB outputs), `advisory.orchestration_run`, `advisory.orchestration_event` (+ RLS & Outbox)

---

## 5. `S14` — `reporting` module (`control-core :8082`)

**Module:** [`services/control-core`](../../services/control-core) (`:8082`, `reporting` module) · **Package:** `io.uacrf.core.reporting`  
**Core Concept:** *Proof for auditors, clean cloud billing, and customer assurance rooms.*

| Class | Responsibility |
|---|---|
| `ReportingController` | Exposes `/v1/reporting/{metering,crosswalk,finops,pilots,billing-isolation,billing/{plans,status,gateway-config,subscription,invoices,invoices/{id}/checkout,invoices/{id}/mark-paid,erp-push,stripe-webhook},webhooks*,integrations*,engagements*,erp-export,oscal-ssp}` and `/v1/assurance-rooms*` |
| `ComplianceAssuranceService` | Builds multi-framework compliance crosswalks and watermarked, expiring **Assurance Rooms** for external auditors and enterprise buyers |
| `MeteringRecorder` (`ReportingModuleConfig`) | Domain-event metering port invoked across `control-core` modules (`MTR-SVC`, `MTR-ASS`, `MTR-ARM`) into `CommercialFinOpsService` |
| `CommercialBillingService` | Manages self-serve subscription plans (`SKU-*`, `ED-*`, with runtime pricing overrides via `UACRF_BILLING_CATALOG_OVERRIDES_JSON`), metered invoice generation from `MTR-*` dimensions, sandbox/live Stripe Checkout sessions (`/v1/reporting/billing/invoices/{invoiceId}/checkout`), constant-time HMAC-SHA256 `Stripe-Signature` webhook settlement (`/v1/reporting/billing/stripe-webhook`), and SSRF-guarded ERP billing sync (`uacrf.billing.erp_synced`) |
| `CommercialFinOpsService` | Tracks SKU usage metering (`Assess`, `Control`, `Recover`, `Evidence`), FinOps cost allocation, pilot tracking, and verifies **billing-outage isolation** (a billing glitch can never interrupt live incident recovery!) |
| `CommercialLifecycleService` | Manages the 6-role commercial RACI workflow, engagement stage progression, ERP CSV/JSON accounting exports, and **OSCAL `1.1.2` System Security Plan (`SSP`)** generation |
| `EcosystemIntegrationService` | Manages governed third-party ecosystem integrations (ITSM/Slack/PagerDuty/SIEM bindings) and chaos freeze windows (`V8__ecosystem_integrations_and_freeze.sql`) |
| `WebhookSubscriptionService` & `WebhookDeliveryDispatcher` | Delivers tenant-subscribed events formatted as **CloudEvents v1.0**, signed with **HMAC-SHA256**, protected by SSRF destination validation, and logged in delivery history |

### Flyway Database Schema (`reporting.*`)
- `reporting.metering_event`, `reporting.assurance_room`, `reporting.finops_allocation`, `reporting.commercial_pilot`, `reporting.billing_subscription`, `reporting.billing_invoice`, `reporting.webhook_subscription`, `reporting.commercial_engagement`, `reporting.webhook_delivery_log`, plus integration & freeze extensions (`V1__init_reporting.sql`–`V9__edge_portal_port_8080.sql`, RLS & Outbox)

---

## 6. `EDGE01` & `UX01` — Unified `edge-gateway` (`:8080`)

### Security (`EdgeSecurityConfig`, `io.uacrf.edge`)
- **Dual Ordered Filter Chains (`@Order(1)` & `@Order(2)`):** `@Order(1)` enforces stateless OAuth2 Resource Server JWT verification and tight `frame-ancestors 'none'` CSP on `/v1/**`, while `@Order(2)` enforces Keycloak/corporate **OAuth2 Authorization Code + PKCE** login (`uacrf.ux.security.oidc-enabled=true` in Helm prod, branded via custom Keycloak theme `infra/keycloak/themes/uacrf` [`loginTheme: "uacrf"`]), Cookie/XOR SPA CSRF tokens, **`OidcRpLogoutSuccessHandler`** (CSRF-protected `POST /logout` invalidating the Spring session/`JSESSIONID` and executing RP-initiated Keycloak `.../protocol/openid-connect/logout` with `id_token_hint`, `client_id`, and `post_logout_redirect_uri` to the `.permitAll()` UACRF-branded `/logged-out` view while respecting reverse-proxy `X-Forwarded-*` headers, supporting both `302` redirects and SPA `Accept: application/json` `{ logoutUrl }` responses used by `AppShell.tsx` `Sign Out`), dev actor-switcher blocking (`403 OIDC_MANAGED_IDENTITY`), and SPA security headers on Portal routes.

### API Routing & Portal BFF (`EdgeProxyController` & `io.uacrf.edge.portal`)
- **`EdgeProxyController`**: Proxies external `/v1/**` calls AND exposes **`forwardInProcess(...)`** for the Portal BFF (eliminating localhost HTTP round-trips), authoritatively injecting `X-UACRF-Actor-Id` and `X-UACRF-Tenant-Id` from verified `Jwt` or `OAuth2User` claims, orchestrating toggle-gated non-prod resets via `/v1/environments/{environmentId}:flush` (`403 PRODUCTION_FLUSH_FORBIDDEN` on `production=true`), and concealing internal endpoints (`/v1/delegations/exchange` -> `404`).
- **`PortalController` + `PortalApiController` + `PortalContextService` + `UacrfEdgeClient`**: Serves the air-gapped **React 19 + TypeScript + Tailwind CSS v4 + React Flow (`@xyflow/react`)** operator SPA (`32` registered React Router routes — `30` static paths plus `/journeys/:journeyId` and `/assess/:assessmentId/report` across `27` page components — behind JSON BFF `/api/bootstrap` [filtering inactive ephemeral timestamped E2E workspaces while preserving session `environmentId` selections under both dev and OIDC modes], `/api/pages/{page}` [including live telemetry, `crosswalk`, `policyStatus`, `sectorProfile`, `learningItems`, and `adaptations`], `/api/context/*`, `/api/v1/**`, topbar `SANDBOX` <-> `LIVE PRODUCTION` switcher, `/setup` **Purge Sandbox**, live **SSE stream `/events/stream`**, and CSV/OSCAL/JSON exports).
- **32 Registered React SPA Routes Across 27 Page Components (`services/edge-gateway/frontend/src/App.tsx` & `src/pages/*`, built into `src/main/resources/static/`):**
  - **Shared Shell & Fallback:** `AppShell` (`components/AppShell.tsx`) + inline `*` not-found fallback in `App.tsx`
  - **Operations & Topology:** `OverviewPage` (`/`), `SetupWizardPage` (`/setup`), `ServicesPage` (`/services`), `AgentsPage` (`/agents` with client-side UUID principal validation & one-click generator), `AiDependenciesPage` (`/ai-dependencies`), `JourneysPage` (`/journeys`), `JourneyDetailPage` (`/journeys/:journeyId`), `ComputePage` (`/compute`), `ResourcesPage` (`/resources`), `DependenciesPage` (`/dependencies`, `@xyflow/react` with clear `Dashed · Awaiting Confirm` legend)
  - **Assess, Control & Recover:** `AssessPage` (`/assess`), `AssessReportPage` (`/assess/:assessmentId/report`), `EvidencePage` (`/evidence`, `/evidence/quality`, surfacing inline item `QUALIFIED`/`MISSING` breakdowns, SHA-256 digests, and interactive S04 WORM Blob Integrity Verifier querying `GET /v1/evidence/blobs/verify`), `ControlPage` (`/control` with S10 bounded recovery proposal creation matching adapter keys + SLO Objective Import Conflict Preview/Resolve via `/v1/objectives/import-preview`, `/control/approvals` with P2 `409` widening guard toggle and Controlled Break-Glass MFA Escalation via `/v1/policy/break-glass`), `RecoverPage` (`/recover` with 8-layer P6 pre-flight check + client-side `CONSUMED` nonce and `EXPIRED` JWS TTL UI enforcement)
  - **AI, Learning & Assurance:** `AdvisoryPage` (`/advisory`, `/advisory/setup`), `OrchestrationPage` (`/orchestration`), `KnowledgePage` (`/knowledge` with dual-approved `Learn -> Adapt` & closure digest controls), `ExperimentsPage` (`/experiments`), `ModelsPage` (`/models`), `AssurancePage` (`/assurance` with 13-framework filter, 15-control crosswalk table & OSCAL `1.1.2` download)
  - **Administration & Integrations:** `ConnectionsPage` (`/settings/connections` with read-only IAM boundary helper & chaos sandbox separation note), `AccessRolesAuditPage` (`/settings/access`, `/settings/roles`, `/settings/audit`), `WebhooksAndGatePage` (`/settings/webhooks` supporting backend channel enums `SLACK_BLOCKS`/`TEAMS_CARD`/`PAGERDUTY_V2`/`CLOUDEVENTS`/`JIRA_ISSUE`/`SERVICENOW_INCIDENT`, live `Test` & `Pause`/`Enable` toggles), `BillingPage` (`/settings/billing`), `AdminSuitePage` (`/settings/admin-suite` with Sector Profile & Autonomy Ceiling binding), `HelpGuidePage` (`/help`, interactive task recipes including Chaos Workbench `:8490` 12-surface telemetry tests, plain-English glossary & route-by-route walkthroughs backing the topbar `Quick Guide`)
- **Automated Verification:** Covered by Playwright end-to-end & WCAG 2.2 AA accessibility checks across all personas in [`infra/e2e/tests/uacrf-portal.spec.ts`](../../infra/e2e/tests/uacrf-portal.spec.ts) and [`infra/e2e/tests/all-personas.spec.ts`](../../infra/e2e/tests/all-personas.spec.ts).

#### Live Signal Contract: PortalApiController.buildOverview to OperatingLandscapeMap.tsx

The **Interactive Closed-Loop Architecture & Critical Sector Map** on `/` (`OperatingLandscapeMap`) renders zero mock fixtures; every node pill, status tone (`emerald` Verified/Healthy, `amber` Attention/Pending, `blue` Profile/Domain Active, `slate` Standby), and click-through inspector panel binds directly to `GET /api/pages/overview`:

| Landscape Node | Backend Feeds Read by `buildOverview` | Key JSON Fields & Pill / Tone Logic |
| :--- | :--- | :--- |
| **External Threats & Operational Changes** | `/v1/control/evaluations`, `/v1/path-certifications` | Counts evaluations with `riskState != NORMAL` and `NOT_INDEPENDENT` path certifications (`valueSummary.spofsBlocked`, `blockingSharedDomains`) -> `{n} Alert · {m} SPOF` (`amber`), `Nominal` (`emerald`), or `Awaiting Signals` (`slate`) |
| **01 · Continuous Observability** | `/v1/connections`, `/v1/services`, `/v1/agent-workloads` | Reads configured connections (`valueSummary.connectedProviders`), workload services, and AI agents -> `{n} Feed(s)` (`emerald`) or `0 Feeds` (`slate`) |
| **02 · Resilience Intelligence & Risk Assessment** | `/v1/path-certifications`, `/v1/evidence/ai-dependencies`, `/v1/assessments`, `/v1/models` | Prioritizes `{n} SPOF Blocked` (`amber`, `NOT_INDEPENDENT`), else `{n} Certified` (`emerald`, `CERTIFIED`/`INDEPENDENT`), else `{n} Assessment(s)` (`emerald` if `aiDependenciesQualified > 0`, else `slate`), plus `SHADOW` ML card count |
| **03 · Adaptive Decision-Making** | `/v1/control/evaluations` (`ORDER BY evaluated_at DESC`), `/v1/agent-workloads` | Reads latest `evals[0]` `riskState` + `observedSliValue` -> `NORMAL` (`emerald`), `UNKNOWN` (`slate`), or elevated/breached states (`amber`) |
| **04 · Policy & Human-Approval Gate** | `/v1/policy/status`, `/v1/policy/proposals` | Reads `opaEnabled`, `opaReachable`, active environment `production` flag, and `PENDING_APPROVAL` proposal count -> `OPA Unreachable` / `{n} Pending` (`amber`), `OPA Strict Prod` / `OPA Enforced` / `Prod Guard On` / `Core Guard Ready` (`emerald`), or `Guard Standby` (`slate`) |
| **05 · Resilience Orchestration** | `/v1/recovery/executions` (`ORDER BY started_at DESC`) | Evaluates `hitlStatus || executionStatus || workflowState` (`HUMAN_CONFIRMED_VERIFIED`, `LIVE_EXECUTED`, `EXECUTED_AND_VERIFIED`, `COMPLETED`, `VALIDATED`) for `emerald`, other tracked executions as `amber`, or `0 Runs` (`slate`) |
| **Operational System Layers** | `/v1/services`, `/v1/agent-workloads`, `/v1/customer-journeys`, `/v1/customer-journeys/rollups` | Reads asset counts and `journeyHealthRows` where `impactStatus == APPROVED` -> `{n} Assets · {m} Journeys` (`blue` when assets > 0, else `slate`) |
| **Resilience & Service Outcomes** | `/v1/assessments`, `/v1/path-certifications`, `/v1/reporting/metering` | Reads P1/P5 reports, P5 certifications, and S14 `meteredEvents` -> `{n} Reports · {m} Metered` (`emerald` when assessments > 0, else `slate`) |
| **Learning & Adaptation** | `/v1/learning/items`, `/v1/adaptations` | Counts open learnings (`status != CLOSED`) and pending adaptations (`status`/`approvalStatus` in `PROPOSED`, `PENDING`, `PENDING_APPROVAL`) -> `{open} Open · {adapt} Adapt` (`amber` when > 0, `blue` when closed/decided items exist, `slate` when empty) |
| **Governance & Compliance + 6 Sector Tiles** | `/v1/sectors/profile` (`V4__sector_resilience_profiles.sql`) | Reads `sectorCode`, `updatedBy`, `maxAutonomyLevel`, `requiresDualApproval`, `displayName`, and `recommendedFrameworks` -> Governance pill `{SECTOR} · L{n}`; bound sector tile shows `DEFAULT · L{n}` (`blue` when `updatedBy == 'default'`/unset) or `ACTIVE · L{n}` (`emerald`) |
