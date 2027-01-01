# Module 3 — Deep Dive: Rules, Assessments, Policy & Durable Recovery (`S05`, `S07`, `S10`, `S11`)

> **Navigation:** [Syllabus](README.md) · [<- Module 2: Ingestion, Evidence & Graph](02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md) · **Module 3: Control, Policy & Recovery** · [Next -> Module 4: AI Safety, ML, Assurance & Lab](04_DEEP_DIVE_AI_SAFETY_ASSURANCE_AND_UI.md)
>
> **Level:** `Level 2B — Control & Governed Recovery` · **Time:** `50 minutes` · **Prerequisites:** [Module 2](02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md)

> **What Happens Here:** Now that UACRF has a clean, tamper-checked dependency map (`S06`) and genuine telemetry (`S04`), four tightly interlocked engines score risk (`S05`), certify backup paths & seal audit proof (`S07`), gate changes behind policy & humans (`S10`), and execute crash-proof recovery with 8-layer verification (`S11`).

---

## 1. End-to-End Safety Chain

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    S05["S05 Core Rules\nNORMAL..CRITICAL or UNKNOWN"] --> S07["S07 Assessments\nP5 9-Axis Path Check +\nP1 RS256 DecisionEnvelope"]
    S07 --> S10["S10 Policy & Authority\nOPA Rego + P2 Graph Delta +\n2-Person Approval -> P3 Token"]
    S10 -->|"Single-Use RS256 Token"| S11["S11 Temporal Saga\nKill Switch + Nonce Consume +\n8-Layer Validate / Compensate"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class S07,S10 coreStyle;
    class S05,S11 denyStyle;
```

---

## 2. Step 1 — Deterministic Stoplights & Safe Objective Imports (`S05`)

**Code:** `services/control-core` (`objectives` module, `:8082`) · **Schema:** `objectives.*` · **UI:** `/control`

### Plain-English Idea
Think of `S05` as a hospital ICU triage nurse holding strict printed clinical thresholds—zero intuition guessing. Teams set target SLO/RTO/RPO objectives in `objectives.service_objective`. When live telemetry hits `/v1/control/evaluate` or `/v1/control/evaluate-telemetry`, `CoreRuleEvaluator` runs transparent, reproducible multi-layer rules (**zero AI guesswork**):

- **Governance Failsafe (`GOV-TEL-001`):** Missing or stale telemetry -> **`UNKNOWN`**.
- **Security (`SEC-AUTH-001`):** Security integrity or identity alert -> **`CRITICAL`**.
- **Application (`APP-ERR-002`, `APP-ERR-001`, `APP-SLO-003`):** Order success `< 75%` -> `CRITICAL`; `< 95%` -> `ELEVATED`; `< 99.5%` -> `GUARDED`.
- **Infrastructure, Platform, Data & AI:** High CPU (`INF-SAT-001 > 85%`), low compute headroom (`INF-CMP-001 < 15%`), storage IOPS (`INF-STR-001 > 80%`), queue backlog (`PLT-QUE-001 > 50`), or AI subgroup safety drift (`AI-SAF-001`) drive `ELEVATED`; packet loss (`INF-NET-001 > 1.0%`) or DB pool exhaustion (`DAT-DB-001 > 90%`) drive **`CRITICAL`**.

### Non-Destructive Objective Import Staging (`AB.3`)
Ever had an external CSV import overwrite carefully tuned production SLOs by mistake?  
`ObjectiveImportService` prevents that with `/v1/objectives/import-preview` (surfaced directly under `/control` via **SLO Objective Import Conflict Preview**): conflicting external updates pause safely inside `objectives.import_conflict` until an operator explicitly chooses `Keep Stricter` or `Accept Imported` (`/v1/objectives/import-resolve/{conflictId}`).

---

## 3. Step 2 — Fault-Domain Independence & Tamper-Proof Receipts (`S07`)

**Code:** `services/control-core` (`assessment` module, `:8082`) · **Schema:** `assessment.*` · **UI:** `/assess`

### Why Backups Still Fail (`PathIndependenceCertifier` — Patent 5)
Imagine a bank boasting *"Primary runs in `us-east-1` and backup runs in `us-west-2`!"*—except both regions authenticate against the same cloud **IdP** or wrap secrets with the same **KMS Key**. When that shared IdP goes down, both regions collapse together.

`PathIndependenceCertifier` systematically inspects primary vs. fallback paths across **9 distinct shared-fate dimensions**:

| `1` | `2` | `3` | `4` | `5` | `6` | `7` | `8` | `9` |
|---|---|---|---|---|---|---|---|---|
| `REGION` | `ZONE` | `CLUSTER` | `IDP` | `KMS_KEY` | `DNS` | `DATA_STORE` | `RELEASE` | `VENDOR` |

Any shared axis fails full independence certification until broken apart.

### Cryptographic Replay (`AssessmentEngineService` — Patent 1)
Every finished resilience assessment is packaged, canonicalized using **`CanonicalJson` (RFC 8785)**, hashed with **SHA-256**, signed with **`EnvelopeSigner` (RS256 JWS)**, and stored in `assessment.decision_envelope`.
Weeks or years later, calling `/v1/decision-replays` re-runs the exact deterministic assessment against the saved snapshot and checks the signature:
- Unaltered? Returns **`VERIFIED`**.
- Even one byte edited in SQL? Immediately catches **`TAMPER_DETECTED`**.

---

## 4. Step 3 — Policy, Material Delta & Two-Person Authorization (`S10`)

**Code:** `services/control-core` (`policy` module, `:8082`) · **Schema:** `policy.*` · **OPA `1.0.0` (`:8181`)** · **UI:** `/control`, `/control/approvals` · **CI/ChatOps:** `POST /v1/policy/ci-gate`, `POST /v1/policy/chatops/approve`

Suppose someone proposes restarting a fleet or shifting 40% of traffic during an incident. `S10` acts like a strict airport security checkpoint:

1. **OPA Rego Decision (`PolicyEvaluator` & `policies/baseline.rego`):**
   OPA always defaults to a zero-assumption deny (`"outcome": "DENY"`, `"DEFAULT_FAIL_CLOSED"`), and evaluates conditions in strict priority order:
   - **Rule 1 (`DENY` — `BLAST_RADIUS_OR_IRREVERSIBILITY_EXCEEDED`):** If `action.reversible != true` OR `action.blastRadius > min(maxBlastRadius, sectorMaxBlastRadius)`. *(Note: even if OPA goes unreachable, `S10` enforces a zero-assumption block with `422 POLICY_DENIED (reason OPA_UNAVAILABLE_FAIL_CLOSED)`!)*
   - **Rule 2 (`RECOMMEND` — `EVIDENCE_PROVISIONAL_OR_UNKNOWN`):** Evidence is not `QUALIFIED`—advise operators only, do not automate.
   - **Rule 3 (`APPROVAL_REQUIRED` — `PRODUCTION_OR_CRITICAL_REQUIRES_DISTINCT_APPROVAL`):** Evidence *is* `QUALIFIED`, and either `environment == "production"`, `graphReconciliationStatus != "COMPLETE"`, `runbook.certified != true`, or `policy.requireDistinctApproval == true`.
   - **Rule 4 (`PREAUTHORIZED` — `NONPROD_REVERSIBLE_CERTIFIED_PATTERN`):** Allowed automatically *only* in non-production when evidence is `QUALIFIED`, action is reversible within blast limits, topology is `COMPLETE`, runbook is certified, and distinct approval isn't required.
   Every decision logs `evaluation_engine`, `policy_version`, and SHA-256 `decision_input_digest` (`V4__opa_decision_audit.sql`, queryable via `GET /v1/policy/status`).

2. **Two-Person Sign-Off (`PolicyAuthorityService`):** The requester **cannot** approve their own recovery proposal (`SELF_APPROVAL_FORBIDDEN`). A distinct authorized human must approve inside `/control/approvals`.

3. **Break-Glass Emergency Path (`BreakGlassService`):** During a true disaster when approvers are unreachable, break-glass grants inside `/control/approvals` (**Controlled Break-Glass Escalation**) require **MFA step-up**, strictly bound expiry (`TTL <= 120m`), and lock the record into mandatory post-incident audit review (`policy.break_glass_grant`).

4. **Material Graph Delta Check (`MaterialGraphDeltaClassifier` — Patent 2):** Right before minting the execution token, `S10` checks whether Neo4j's `graphRevision` changed since approval (`IMMATERIAL` proceeds; `WIDENING` returns HTTP `409`, **invalidates the approval**, and forces fresh re-evaluation!).

5. **Single-Use Token Issuance (Patent 3):** Only after passing all checks does `S10` sign and mint a short-lived `BoundedRecoveryAuthorization` JWS.

---

## 5. Step 4 — Crash-Proof Execution & 8-Layer Rollback (`S11`)

**Code:** `services/recovery-service` (`:8090`) · **Schema:** `recovery.*` · **Temporal `1.25` (`:7233`)** · **UI:** `/recover`

Look at everything protecting production inside `recovery-service`:

| Defense Layer | Mechanism in Code | What Disaster It Prevents |
|---|---|---|
| **Global/Tenant Kill Switch** | `recovery.kill_switch_state` checked before any step | Lets on-call halt *all* automated recovery in one click (`/v1/recovery/kill-switch`) |
| **Nonce Burn (No Replay)** | `INSERT INTO recovery.consumed_nonce` | Guarantees a `BoundedRecoveryAuthorization` JWS works **at most once** |
| **Dual-Gated Live Mode & HITL Confirm** | `liveModeEnabled` + `NFR-SEC-003` + `/recover` `confirm-manual` | Defaults safely to **`DRY_RUN_SIMULATED`** (`PROPOSED_AWAITING_HUMAN`): emits an audited action plan for human execution without write credentials, then confirms via **Confirm & Verify** against live read-only `S05` health (`HUMAN_CONFIRMED_VERIFIED`). |
| **Temporal Durable Saga** | `RecoveryWorkflowImpl` + `RecoveryActivitiesImpl` | If a Kubernetes pod crashes mid-failover, Temporal resumes the exact workflow state rather than leaving half-broken infrastructure |
| **Cloud Adapter SPI** | `CloudComputeScalingAdapter`, `CloudTrafficFailoverAdapter`, `KubernetesLocalRollbackAdapter`, `{Aws,Azure,Gcp,Oci}LiveRecoveryGateway` | Keeps action execution tightly bounded to `targetCanonicalIds`, `maximumTargets`, and `maximumTrafficPercentage` |
| **8-Layer Validation + Auto-Undo** | `CrossLayerValidator` (**Patent 6**) | Verifies **all 8 layers** against live read-only feeds (`S03 /v1/connections`, `S06 /v1/graph/reconcile`, `S05 /v1/control/evaluations`, `S04 /v1/evidence/packages`, `S10 /v1/policy/status`, `S09 /v1/advisory/config` + optional `synthetic-probe-url`): `Infra -> Platform -> App -> Data -> Security -> AI -> SLO -> Synthetic Customer Journey Probe`. If any mandatory layer fails after failover, Temporal automatically triggers `compensate()` rollback! |

---

## 6. Hands-On Try-It Exercise (`UX01` + Chaos Workbench)

1. Open **`http://127.0.0.1:8490/`** -> Select **`Azure AKS Store Demo`** (`azure-store`).
2. Click **`4. Mid-Approval Graph Widening (409)`** to simulate a new dependency attaching mid-review, then check **`http://127.0.0.1:8080/control`** and **`/control/approvals`**.
3. Open **`http://127.0.0.1:8080/assess`** and compare primary vs. failover path independence checks across `IDP`, `KMS_KEY`, `DNS`, and `REGION`.
4. Open **`http://127.0.0.1:8080/recover`** and inspect the kill switch banner, proposed HITL dry-run recovery plans (`PROPOSED_AWAITING_HUMAN`), and **Confirm & Verify** audit history.

---

## 7. Module 3 Self-Check Quiz

1. **Q1:** Two cloud teams claim multi-region disaster recovery (`AWS us-east-1` + `us-west-2`), yet both share the exact same `KMS_KEY` and corporate `IdP`. Which service and patent catches this before an outage hits?
2. **Q2:** A proposal has `action.reversible = false`, `environment = "staging"`, and `evidenceQualification = "QUALIFIED"`. What does `policies/baseline.rego` return?
3. **Q3:** What happens inside `S10` if OPA (`:8181`) crashes or times out in production?
4. **Q4:** What are the exact limits enforced on an emergency **Break-Glass** grant (`BreakGlassService`)?
5. **Q5:** Why does `S11` validate an **8th layer** (`Synthetic Customer Journey Probe`) even if AWS infrastructure, Kubernetes pods, and SLO numbers look green after a recovery step?

<details>
<summary><strong>Click to reveal Module 3 Answer Key</strong></summary>

1. **A1:** `S07` (`control-core` `assessment` -> **`PathIndependenceCertifier`**, **Patent 5**) systematically tests **9 shared-fate axes** including `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `REGION`, `ZONE`, `CLUSTER`, `RELEASE`, and `VENDOR`, blocking false independence certification until separated.
2. **A2:** **`DENY`** (`BLAST_RADIUS_OR_IRREVERSIBILITY_EXCEEDED`). Rule 1 checks irreversibility first; non-reversible automated mutations are blocked even in non-production staging.
3. **A3:** Zero-assumption **`422 OPA_UNAVAILABLE_FAIL_CLOSED`** / `DENY`. Production (`strictFailClosed = true`) never waves changes through when OPA is unreachable.
4. **A4:** Requires **MFA step-up verification**, enforces a hard bounded expiration (**`TTL <= 120` minutes**), and flags the action inside `policy.break_glass_grant` for mandatory post-incident audit review.
5. **A5:** Because infrastructure pods can report "Running" while real users still fail to check out (e.g., broken payment callback or DNS misrouting). If *any* of the 8 layers fails—including the real end-to-end synthetic customer journey probe—Temporal automatically calls `compensate()` to roll back.

</details>

---

**Next step:** Explore AI safety arbitration (`P7`), ML shadow drift protection, `Learn -> Adapt`, `OSCAL 1.1.2`, and run the full hands-on lab in **[Module 4: AI Safety, Shadow Math, Assurance & Lab](04_DEEP_DIVE_AI_SAFETY_ASSURANCE_AND_UI.md)**.
