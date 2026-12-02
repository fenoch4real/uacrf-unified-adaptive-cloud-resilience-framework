# Milestones 6–8 Flows — Knowledge, Advisory Dissent (P7), Learning, Quantitative Math & Ray/Keras ML

> **Plain-English Summary:** AI helpers and predictive models can speed up incident triage, **but** they never get to push production buttons on their own. Below are the two flows covering safe AI agent triage (`S09`) and the optional toggle-gated Keras 3 + Ray ML pipeline (`S08` + `services/ml-trainer`).

## 1. AI Advisor Triage & Blocking Critic Dissent Preservation (`S09` / `P7`)

```mermaid
sequenceDiagram
    actor Human as Human Reviewer (Daniel)
    participant UX as UX01 Advisory View
    participant S09 as S09 Agent Advisors (P7)
    participant CRIT as Critic Advisor
    participant ARB as DeterministicArbiter
    participant S08 as S08/S12 Knowledge & Learning

    Human->>UX: Request advisory run on case AR-104
    UX->>S09: POST /v1/advisory/runs
    S09->>S09: Scan Prompt Injection + Budget + Kill Switch
    S09->>S08: Cite approved OPS-2210 & ARCH-1187
    S09->>CRIT: Generate adversarial counter-check
    CRIT-->>S09: Blocking Dissent (UNRESOLVED / BLOCKING_CONCERN)
    S09->>ARB: Arbitrate canonically sorted agent proposals (order-invariant)
    ARB-->>UX: Draft finding + Preserved Critic Dissent (Human review required)
    Note over UX,S08: Accepting draft NEVER closes learning items or qualifies probes
```

## 2. Optional Toggle-Gated Keras 3 + Ray (`Data / Tune / Train / Serve`) & Drift Demotion (`S08` + `ml-trainer`)

```mermaid
sequenceDiagram
    actor Operator as ML / SRE Operator
    participant UX as UX01 /models
    participant S08 as S08 Knowledge Service (:8091)
    participant MLT as ml-trainer (:8094 Python)
    participant RAY as Ray (Data -> Tune -> Train -> Serve)

    Operator->>UX: Enable tenant toggle & submit Ray + Keras job
    UX->>S08: POST /v1/models/training-jobs
    S08->>S08: Verify BOTH server flag AND tenant toggle ON (else 403)
    S08->>MLT: POST /v1/train (non-synthetic dataset ref)
    MLT->>RAY: Ray Data split -> Ray Tune HPO -> Ray Train Keras 3 -> Ray Serve SHADOW
    RAY-->>MLT: Calibration Brier, Fairness Gap, Drift Score + .keras checkpoint
    MLT-->>S08: Return SHADOW candidate metrics
    S08->>S08: Register ModelCard (promotion_stage = SHADOW)
    Note over Operator,S08: Later, if POST /v1/models/{id}/drift-check sees drift > 0.15, stage reverts to SHADOW automatically
```
