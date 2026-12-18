# S05 Objectives/Rules & S10 OPA Policy / Bounded Authority Specification

> **Purpose:** Continuous SLO/risk evaluation (`S05`) and deterministic OPA Rego + two-person policy gating (`S10`) ensure resilience posture reacts immediately to degradation without letting anyone bypass governance checks in an emergency.

---

## Service Snapshot

| Service | Module | Port | Owned Database | Exclusive Authority |
|---|---|---|---|---|
| **S05** Objectives & Core Rules | `services/control-core` (`objectives` module) | `8082` | `uacrf_core` (`objectives` schema) | Versioned SLO/RTO/RPO objectives, deterministic `RiskState` rules, non-destructive import staging |
| **S10** Policy & Bounded Authority | `services/control-core` (`policy` module) | `8082` | `uacrf_core` (`policy` schema + **OPA `1.0.0`** `:8181`) | Zero-assumption OPA Rego verdicts, two-person approvals, break-glass grants, `P2` delta & `P3` RS256 tokens |

---

## Core Requirements & Invariants

1. **Objectives & Zero-Assumption Rule Engine (`S05`):**
   - Stores versioned SLI/SLO/RTO/RPO targets and evaluates multi-layer rule packs (`APP-*`, `INF-*`, `AI-*`, `SEC-*`, `GOV-*`) into `RiskState` (`NORMAL`, `GUARDED`, `ELEVATED`, `CRITICAL`, `UNKNOWN`).
   - Missing or expired telemetry strictly transitions to `UNKNOWN` rather than failing open (`GOV-TEL-001`).

2. **Live OPA Policy Gate & Separation of Duties (`S10`):**
   - Evaluates proposals against `policies/baseline.rego` (`DENY`, `RECOMMEND`, `APPROVAL_REQUIRED`, `PREAUTHORIZED`) using live `graphReconciliationStatus`, `runbookCertified`, `sectorMaxBlastRadius`, and `requireDistinctApproval`.
   - In Helm production (`infra/helm/uacrf/values.yaml`), `control-core` (`policy` module) runs with an `openpolicyagent/opa:1.0.0` localhost sidecar (`UACRF_OPA_ENABLED=true`, `UACRF_OPA_STRICT_FAIL_CLOSED=true`, console decision logs, optional signed `opa.bundleUrl`), enforcing a zero-assumption block (`DENY`) on OPA outage or malformed output.
   - Persists `evaluation_engine`, `policy_version`, and SHA-256 `decision_input_digest` (`V4__opa_decision_audit.sql`), exposes `GET /v1/policy/status`, and blocks proposer self-approval (`403 SELF_APPROVAL_FORBIDDEN`).

3. **Pre-Execution Graph Delta Check (`P2`):** Before issuing execution authority, `MaterialGraphDeltaClassifier` verifies the live Neo4j topology revision against proposal creation and invalidates authorization (`409 MATERIAL_GRAPH_DELTA_INVALIDATED`) on widening or target shifts.

4. **Single-Use Execution Tokens (`P3`):** Issues short-lived, audience-bound, target-allowlisted RS256 `BoundedRecoveryAuthorization` tokens backed by a transactional nonce ledger. `PolicyAuthorityService` dynamically derives target/action-scoped `validationPlanId` (`val-plan-<targetSlug>`) and `compensationPlanId` (`comp-<actionSlug>-<targetSlug>`) and honors bounded caller-supplied `IssueAuthorizationRequest` overrides (`maximumTrafficPercentage`, `verificationPlanId`, `compensationPlanId`).
