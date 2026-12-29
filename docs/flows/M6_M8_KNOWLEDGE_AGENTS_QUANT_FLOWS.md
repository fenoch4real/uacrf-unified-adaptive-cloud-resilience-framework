# Milestones 6–8 Flows — Knowledge, Advisory Dissent (P7), Learning, Quantitative Math & Ray/Keras ML

> **Plain-English Summary:** AI helpers and predictive models can speed up incident triage, **but** they never get to push production buttons on their own. Below are the two flows covering safe AI agent triage (`S09`) and the optional toggle-gated Keras 3 + Ray ML pipeline (`S08` + `services/ml-trainer`).

## 1. AI Advisor Triage & Blocking Critic Dissent Preservation (`S09` / `P7`)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Human as Human Reviewer (Daniel)
    participant UX as UX01 Advisory View
    participant S09 as S09 Agent Advisors (P7)
    participant GND as S04/S06/S07/S08 Grounding
    participant CRIT as 3-Role Coordinator & Critic
    participant ARB as DeterministicArbiter

    Human->>UX: Request advisory run or 3-role coordinated pipeline on case
    UX->>S09: POST /v1/advisory/runs or /v1/advisory/runs/coordinated
    S09->>S09: Scan Prompt Injection + Budget + Kill Switch
    S09->>GND: Query live evidence packages, Neo4j graph, P5 SPOFs & approved KB articles
    GND-->>S09: Grounded citations, empirical gaps & SPOF list (or safe ADR-002 fallback)
    S09->>CRIT: Run EVIDENCE_READER -> RECOVERY_PLANNER -> ADVERSARIAL_CRITIC checkpoints
    CRIT-->>S09: Proposals + Blocking Dissent (UNRESOLVED / BLOCKING_CONCERN)
    S09->>ARB: Arbitrate canonically sorted agent proposals (order-invariant)
    ARB-->>UX: Draft finding + Preserved Critic Dissent + P7 Digest (Human review required)
    Note over UX,ARB: Accepting draft NEVER closes learning items or qualifies probes (CI-verified via llm_regression_corpus.json / US-04-05)
```

## 2. Optional Toggle-Gated Keras 3 + Ray (`Data / Tune / Train / Serve`) & Drift Demotion (`S08` + `ml-trainer`)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Operator as ML / SRE Operator
    participant UX as UX01 /models
    participant S08 as S08 Knowledge Service (control-core :8082)
    participant MLT as ml-trainer (:8094 Python)
    participant RAY as Ray (Data -> Tune -> Train -> Serve)

    Operator->>UX: Enable tenant toggle & submit Ray + Keras job
    UX->>S08: POST /v1/models/training-jobs
    S08->>S08: Verify BOTH server flag AND tenant toggle ON (else 403)
    S08->>MLT: POST /v1/train (non-synthetic dataset ref -> Parquet / SQL loader)
    MLT->>RAY: Ray Data split -> Ray Tune HPO -> Ray Train Keras 3 -> Ray Serve SHADOW
    RAY-->>MLT: Calibration Brier, Fairness Gap, Drift Score + .keras checkpoint
    MLT-->>S08: Return SHADOW candidate metrics
    S08->>S08: Register ModelCard (promotion_stage = SHADOW)
    Operator->>UX: POST /v1/models/{id}/promote (distinct reviewer + Brier<=0.12, Fairness<=0.05, Drift<=0.15)
    Note over Operator,S08: Synthetic/unconfigured live data fails 422, and live drift > 0.15 auto-demotes BOUNDED_AUTOMATION -> SHADOW
```

## 3. Critical Sector Profiles & Closed-Loop `Learn -> Adapt` Proposal Flow (`S02` + `S08`)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Proposer as SRE / Incident Lead
    actor Owner as Accountable Reviewer
    participant S02 as S02 Sector Profile (control-core :8082)
    participant S08 as S08 Adapt Lifecycle (control-core :8082)
    participant CORE as S05/S10 Deterministic Core

    Proposer->>S02: PUT /v1/sectors/profile (e.g. HEALTHCARE, maxAutonomy=2, dualApproval=true)
    S08->>CORE: Deterministic rules & OPA gates enforce sector ceiling unconditionally
    Proposer->>S08: POST /v1/adaptations/propose (POLICY_THRESHOLD, RUNBOOK, or FAULT_DRILL)
    Owner->>S08: POST /v1/adaptations/{id}/decision (reviewer != proposer)
    S08-->>Owner: Status APPROVED + outbox learning.adaptation.decided
```
> **Live Portal Grounding:** `PortalApiController.buildOverview` on `edge-gateway (:8080)` fetches `/v1/sectors/profile`, `/v1/policy/status`, `/v1/learning/items`, and `/v1/adaptations` to drive the `OperatingLandscapeMap` closed-loop status pills (`Verified / Healthy`, `Attention / Pending`, `Awaiting Data / Standby`) on `/`.
