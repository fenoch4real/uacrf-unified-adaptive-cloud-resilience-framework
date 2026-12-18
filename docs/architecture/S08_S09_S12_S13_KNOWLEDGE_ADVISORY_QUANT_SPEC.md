# S08 Knowledge, S12 Learning, S13 Experiments, S09 Advisors, Quantitative Engine & `ml-trainer` Specification

> **Purpose:** Turn operational incidents into verified fixes, test risky changes via guardrailed fault drills, and keep AI advisors and ML forecasters helpful **without ever granting them write authority over deterministic policy (`S05`/`S10`/`S11`)**.

---

## Service Snapshot

| Service | Module | Port | Owned Store | Exclusive Authority |
|---|---|---|---|---|
| **S08 / S12 / S13** Knowledge, Learning & Quant | `services/control-core` (`knowledge` module) | `8082` | `uacrf_core` (`knowledge` schema) | Governed runbooks, learning closure, guarded drills, `Learn -> Adapt` proposals, Model Cards, §10.5 shadow math |
| **MLT01** ML Trainer Sidecar *(Optional)* | `services/ml-trainer` | `8094` | Stateless / Parquet & SQL read | Toggle-gated Keras `3.15+` + Ray `2.60+` (`Data`, `Tune`, `Train`, `Serve`) `SHADOW` forecasters |
| **S09** AI Advisors & Dissent Arbiter | `services/advisory-service` | `8092` | `uacrf_advisory` | Sandboxed LLM triage, PII/SSRF firewall, permutation-invariant Dissent Arbiter (`P7`), orchestration ledgers |

---

## Core Requirements & Invariants

1. **Governed Knowledge Base (`S08`):** Enforces quarantine and two-person approval (`SELF_APPROVAL_FORBIDDEN`) for runbooks and architecture records; citations provide traceable context but cannot fake missing live health probes.

2. **Verified Closed-Loop Learning (`S12`):** Blocks closing incident learning items (`409 VERIFICATION_REQUIRED`) until verified SHA-256 rule, runbook, or regression test artifact digests are linked (`FR-LRN-002`).

3. **Guardrailed Fault Experiments (`S13`):** Evaluates caller-supplied experiment telemetry (`[Caller-Supplied Telemetry]` ledger summaries in `KnowledgeGovernanceService.runExperiment`) inside strict blast-radius caps and aborts automatically (`ABORTED_BY_GUARDRAIL`) whenever customer SLO guardrails breach, while live infrastructure fault injection executes separately via `infra/chaos/`.

4. **Quantitative Shadow Model (`§10.5` — `QuantitativeShadowEngine`):** Evaluates recovery trajectory metrics `r(t+1)`, systemic score `S(t)`, capability index `RCI(t)`, and effective resilience `ER(t)` strictly in `SHADOW_NON_AUTHORITATIVE` mode for empirical benchmarking.

5. **Closed-Loop `Learn → Adapt` Adaptation Proposals (`AdaptationLifecycleService`, `V5`):** Closes Appendix A's lifecycle completion rule by turning learning findings into owner-assigned `adaptation_proposal` records (`POLICY_THRESHOLD`, `RUNBOOK`, `FAULT_DRILL`) requiring separation of duties (`reviewer != proposer`) via `POST /v1/adaptations/propose` and `POST /v1/adaptations/{id}/decision`.

6. **AI Model Cards & Dual-Gated Keras 3 + Ray ML Pipeline (`FR-ADP-001` / `FR-ADP-002`):**
   - `MlPromotionService` registers Model Cards in `knowledge.ai_model_card` (`SHADOW` stage at birth), blocks promotion unless `calibrationBrier <= 0.12`, `fairnessGap <= 0.05`, `driftScore <= 0.15`, a fallback strategy is set, and a second reviewer approves—and auto-demotes models back to `SHADOW` (`evaluateDriftAndAutoDemote`) if live drift exceeds `0.15`.
   - `MlTrainingOrchestrationService` + `services/ml-trainer` orchestrate **Ray Data**, **Ray Tune**, **Ray Train + Keras `3.15+`**, and **Ray Serve** (`SHADOW_NON_AUTHORITATIVE`) **only when both** `UACRF_ML_TRAINING_ENABLED=true` and the per-tenant toggle (`knowledge.ml_training_policy`) are enabled.
   - `uacrf_ml_trainer/features.py` supports live **Parquet** (`pyarrow` / `ray.data.read_parquet`) and parameterized **SQL** (`psycopg` PostgreSQL / `sqlite3`) with zero-assumption `UACRF_ML_REQUIRE_LIVE_DATASET=true` enforcement in Kubernetes (`infra/helm/uacrf/templates/ml-trainer.yaml`, `mlTrainer.enabled: false` default).

7. **Solution-Specific Agent Advisors & Runtime Ledgers (`S09`):** Operates behind a prompt-injection firewall (`422 PROMPT_INJECTION_BLOCKED`), dynamic token budget cap (`429 BUDGET_EXHAUSTED`), advisory kill switch, SSRF and PII-scrubbing multi-provider LLM gateway (`EnterpriseLlmGateway` + `GcpVertexCredentialResolver` for `OpenAI`/`Bedrock`/`Azure`/`Vertex`/`OCI`), read-only live context grounding across `S04`/`S06`/`S07`/`S08` (`AdvisoryContextGroundingService`), fixed 3-role coordinated fan-out (`EVIDENCE_READER -> RECOVERY_PLANNER -> ADVERSARIAL_CRITIC` at `POST /v1/advisory/runs/coordinated`), permutation-invariant `DeterministicArbiter` (`P7` keeping blocking Critic dissent intact), and checkpointed `V3`/`V4` run ledgers (`OrchestrationRunService`).

---

## Agent & ML Architecture Component Matrix

| Concern | Execution Path / Mode | Components & Storage | Hard Guardrails (`ADR-002` / `P7`) |
|---|---|---|---|
| **Single-Turn Grounded Advisor** | `POST /v1/advisory/runs` | `AdvisoryAgentService` -> `AdvisoryContextGroundingService` -> `EnterpriseLlmGateway` -> `advisory.advisory_finding` (`V1`–`V4`) | Advisory kill switch (`409`), prompt-injection scan (`422`), token cap (`429`), PII scrub, SSRF block, Critic gaps retained |
| **3-Role Coordinated Agent Pipeline** | `POST /v1/advisory/runs/coordinated` | `OrchestrationRunService` (`V3`/`V4`) executing deterministic 3-step fan-out (`EVIDENCE_READER -> RECOVERY_PLANNER -> ADVERSARIAL_CRITIC`) -> `DeterministicArbiter` (`P7`) | Fixed non-looping step budget (`maxSteps=3`), SHA-256 checkpoint ledger, permutation-invariant sort, blocking Critic dissent never silenced |
| **Multi-Provider LLM Gateway** | `DETERMINISTIC`, `OPENAI`, `AMAZON_BEDROCK`, `AZURE_OPENAI`, `GOOGLE_VERTEX`, `OCI_GENAI` | `EnterpriseLlmGateway`, `GcpVertexCredentialResolver` | Outbound prompt PII scrubber, SSRF destination validator, non-authoritative synthesis only |
| **ML Dataset Ingestion & Ray + Keras 3 Training** | `POST /v1/models/training-jobs` -> `POST /v1/train` | `MlTrainingOrchestrationService` (`S08`) -> `FastAPI` (`ml-trainer` `:8094`) -> `features.py` (`Parquet` + `psycopg`/`sqlite3`) -> `Ray Data -> Ray Tune -> Ray Train (Keras 3) -> Ray Serve` | Dual gate (`UACRF_ML_TRAINING_ENABLED=true` AND per-tenant toggle), `validate_dataset_ref` (`422 SYNTHETIC_FALLBACK_FORBIDDEN`), `UACRF_ML_REQUIRE_LIVE_DATASET=true` (`422 LIVE_DATASET_REQUIRED`), starts in `SHADOW` |
| **Model Card Promotion & Drift Auto-Demotion** | `POST /v1/models/{id}/promote` & `POST /v1/models/{id}/drift-check` | `MlPromotionService`, `knowledge.ai_model_card` (`V3`) | Two-person approval (`403 SELF_APPROVAL_FORBIDDEN`), `calibrationBrier <= 0.12`, `fairnessGap <= 0.05`, `driftScore <= 0.15`, fallback required; live `driftScore > 0.15` auto-demotes back to `SHADOW` |
| **Quantitative Shadow Math & Protected Customer AI (`AWL`)** | `POST /v1/quantitative/benchmarks` & `S02`/`S04`/`S05` | `QuantitativeShadowEngine` (`§10.5`), `CatalogService` (`AWL`), `QualificationEngine` (6 AI checks), `CoreRuleEvaluator` (`AI-*`) | `SHADOW_NON_AUTHORITATIVE` math cannot override OPA/`S05`; customer AI workloads require live empirical fallback/drift checks |
