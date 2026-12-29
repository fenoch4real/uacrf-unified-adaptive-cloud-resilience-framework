# S11 Temporal Recovery Orchestrator, P3 Adapters & P6 Validation Specification

> **Purpose:** Executes policy-authorized recovery actions as crash-proof Temporal workflows and refuses to declare recovery complete until all 8 stack layers—ending with a live synthetic customer probe—pass or automatically roll back.

---

## Service Snapshot

| Service | Module | Port | Owned Store | Exclusive Authority |
|---|---|---|---|---|
| **S11** Recovery Orchestrator | `services/recovery-service` | `8090` | `uacrf_recovery` (+ **Temporal `1.25`** `:7233`) | Kill switch enforcement, single-use nonce consumption (`P3`), durable sagas, 8-layer validator (`P6`) |

---

## Core Requirements & Invariants

1. **Operator Kill Switch & Authorization Validation (`P3`):** Rejects execution immediately when the tenant/environment kill switch is active (`409 KILL_SWITCH_ACTIVE`), validates RS256 expiration, tenant/environment scope, exact adapter audience binding, and target canonical ID allowlists (`403 TARGET_SUBSTITUTION_FORBIDDEN`), and consumes single-use nonces atomically (`409 NONCE_REPLAY_DETECTED`).

2. **Durable Temporal Orchestration & Bounded Cloud Adapters:**
   - Executes remediation workflows (`RecoveryWorkflow` / `RecoveryWorkflowImpl`) through allowlisted `ProviderActionAdapter` implementations (`KubernetesLocalRollbackAdapter`, `CloudTrafficFailoverAdapter`, `CloudComputeScalingAdapter`) spanning Kubernetes, AWS, GCP, Azure, and OCI.
   - Live gateways (`{Gcp,Aws,Azure,Oci}LiveRecoveryGateway`) remain disabled by default (`DRY_RUN_SIMULATED`) unless server config, per-tenant live toggle, and separate execution credentials (`NFR-SEC-003`) are all enabled.

3. **8-Layer Cross-Layer Validation & Auto-Compensation (`P6`):** Validates recovery sequentially through `CrossLayerValidator` across `Infra -> Platform -> App -> Data -> Security -> AI Workload -> SLO -> Synthetic Customer Journey Probe` (`JOURNEY_PROBE`). Live executions query read-only `S03` (`/v1/connections`), `S06` (`/v1/graph/reconcile`), `S05` (`/v1/control/evaluations`), `S04` (`/v1/evidence/packages`), `S10` (`/v1/policy/status`), `S09` (`/v1/advisory/config`), and an optional configured HTTP journey check (`uacrf.recovery.validator.synthetic-probe-url` / `UACRF_SYNTHETIC_PROBE_URL`), failing closed when any mandatory probe degrades or returns disqualified/broken state. Dry-run previews preserve `[PROPOSED HITL DRY-RUN PREVIEW]` diagnostics without fabricated metric claims, and any mandatory failure during execution triggers automatic `adapter.compensate(...)` (`COMPENSATED`) against `ExecuteRecoveryRequest.previousVersion`, falling back to `auth.compensationPlanId()` or `"baseline-prior-verified"`.

4. **HITL-First Confirmation & Live-Mode Toggle (`V4__hitl_manual_confirm.sql`):** Defaults safely to Human-in-the-Loop (`PROPOSED_AWAITING_HUMAN`), letting operators verify manual steps against live `S05`/`S04` state (`POST /v1/recovery/executions/{executionId}/confirm-manual` -> `HUMAN_CONFIRMED_VERIFIED` or `HUMAN_ROLLED_BACK`) and control per-tenant automated execution eligibility via `GET/POST /v1/recovery/live-mode`.

5. **Deferred Live Cloud Recovery Verification (`Pending Later`):** While `{Gcp,Aws,Azure,Oci}LiveRecoveryGateway` are implemented and verified with `MockRestServiceServer` unit tests and `DRY_RUN_SIMULATED` integration tests, **live recovery execution against real cloud accounts** (separate `S11` IAM/SA/Entra/OCI execution roles, AWS STS `AssumeRole` in `S11`, setup scripts, and live rollback/scale drills) is deferred for Phase 4 customer rollout.
