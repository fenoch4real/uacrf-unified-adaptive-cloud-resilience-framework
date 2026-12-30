# UACRF Activity Diagrams (Step-by-Step Decision Branches)

> **How to Read This Guide:** Activity diagrams work like **safety checklists or flowcharts**. All 16 diagrams use compact horizontal (`LR`) lanes so every yes/no rule, safety cutoff, HTTP guard, and automatic compensation branch fits cleanly in view.

### Table of Contents
| ID | Decision Workflow | Services |
|---|---|---|
| [`AD-01`](#ad-01-unified-uacrf-lifecycle-assess---control---recover---evidence---learn) | Unified Closed-Loop Resilience Lifecycle | `S03`–`S12` |
| [`AD-02`](#ad-02-deterministic-evidence-qualification--no-synthetic-fallback-activity-s04) | No-Synthetic-Fallback Evidence Gate (`P4`) | `S04` |
| [`AD-03`](#ad-03-neo4j-58-label-ontology-validation--dependency-inspection-s06) | Neo4j `58`-Label/`55`-Rel Ontology Check | `S06`, `UX01` |
| [`AD-04`](#ad-04-correlation-domain-path-certification-p5--report-issuance-s07) | 9-Axis Path Independence (`P5`) & Report Review | `S07` |
| [`AD-05`](#ad-05-continuous-core-control-rule-evaluation-state-machine-s05) | Core Control Risk State Machine | `S05` |
| [`AD-06`](#ad-06-pre-execution-materialgraphdelta-p2--bounded-recovery-activity-s10-s11) | Kill Switch, `P2` Graph Delta & `P6` Auto-Undo | `S10`, `S11` |
| [`AD-07`](#ad-07-controlled-experiment-guardrails--learning-closure-activity-s12-s13) | Guarded Experiments & Verified Learning Gate | `S12`, `S13` |
| [`AD-08`](#ad-08-solution-specific-agent-advisors-s09--quantitative-shadow-isolation) | AI Advisors (`P7` Dissent) & Quantitative Shadow | `S09`, `S13` |
| [`AD-09`](#ad-09-piiphipan-scrubbing-data-residency-routing--worm-retention-reg-gdpr-reg-hipaa) | Privacy Scrubbing, Residency & WORM Lock | `S03`, `S04` |
| [`AD-10`](#ad-10-scheduled-neo4j-anti-tamper-drift-reconciliation-activity-fr-gph-007) | Scheduled Neo4j Anti-Tamper Drift Scanner | `S06` |
| [`AD-11`](#ad-11-cicd-quality-golden-llm-regression--supply-chain-security-gate-activity-us-04-05-us-08-06-reg-ssdf-reg-fedramp) | CI/CD Quality, Golden LLM, 42-Spec E2E & SSDF Gate | `CI`, `S09`, `Services` |
| [`AD-12`](#ad-12-multi-framework-common-control-crosswalk--external-assurance-room-activity-s14) | Compliance Crosswalk & Watermarked Rooms | `S14` |
| [`AD-13`](#ad-13-four-cloud-provider-onboarding-workload-identity--cross-cloud-recovery-selection-gcp-aws-azure-oci) | 4-Cloud Onboarding & Cross-Cloud Failover | `S03`, `S07` |
| [`AD-14`](#ad-14-dual-gated-keras-3--ray-ml-training-promotion-gate--auto-drift-demotion-fr-adp-001-fr-adp-002) | Dual-Gated Keras 3 + Ray ML & Drift Demotion | `S08`, `ml-trainer` |
| [`AD-15`](#ad-15-critical-sector-profile-binding--dual-approved-learn---adapt-workflow-s02-s08) | Sector Profile Ceilings & `Learn -> Adapt` Gate | `S02`, `S08`, `UX01` |
| [`AD-16`](#ad-16-customer-journey-capability-binding-impact-approval--live-overview-rollup-s02-s05-s07-s08-s14) | Journey Capability Binding, Impact Review & Live Overview Rollup | `S02`, `S05`, `S07`, `S08`, `S14`, `UX01` |

---

## `AD-01`: Unified UACRF Lifecycle (`Assess -> Control -> Recover -> Evidence -> Learn`)
*Walks through the complete loop from telemetry arriving to verified learning closure after an incident.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Start(["Ingest Telemetry\n& Topology"]) --> Mode{"Provenance?"}
    Mode -- "LIVE_ADAPTER" --> CollectLive["Collect AWS/GCP/\nAzure/OCI/OTel"]
    Mode -- "SAMPLE_LOCAL" --> CollectSample["Generate SAMPLE_ONLY\nLab Scenario"]
    CollectLive & CollectSample --> Project["S06 Validate 58/55\n& Neo4j MERGE"]
    Project --> AssessChain["S04 Qualify -> S07 P5 Path\n-> S05 Core Control Rules"]
    AssessChain --> Risk{"RiskState"}
    Risk -- "NORMAL / UNKNOWN" --> Monitor["Monitor & Flag Gaps"]
    Risk -- "ELEVATED / CRITICAL" --> Proposal["S10 Reversible Plan\n+ OPA Gate"]
    Proposal --> Approval{"2-Person OK &\nP2 Delta Safe?"}
    Approval -- "No" --> Hold["Block Execution &\nRequire Re-Review"]
    Approval -- "Yes" --> Exec["S11 P3 Adapter +\nP6 8-Layer DAG"]
    Exec --> Valid{"Mandatory\nProbes OK?"}
    Valid -- "Yes" --> Learn["S12 Learning Closure\n+ Seal P1 Envelope"]
    Valid -- "No" --> Comp["Bounded Compensation\n-> COMPENSATED"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class AssessChain,Proposal,Approval coreStyle;
    class Exec,Learn advisoryStyle;
    class CollectSample triggerStyle;
    class Hold,Comp denyStyle;
    class Project storageStyle;
```

---

## `AD-02`: Deterministic Evidence Qualification & `No-Synthetic-Fallback` Activity (`S04`)
*Illustrates how `S04` rejects documentation or LLM summaries as proof of operational readiness, locks empirical evidence into WORM storage, and leaves gaps explicitly `UNKNOWN`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Submit(["Submit Evidence Item"]) --> KindCheck{"KNOWLEDGE_DOC,\nADVISORY_DRAFT, RUNBOOK,\nor LLM_SUMMARY?"}
    KindCheck -- "Yes" --> Reject["422 SYNTHETIC_\nFALLBACK_FORBIDDEN\n(Probe stays UNKNOWN)"]
    KindCheck -- "No" --> RevCheck{"Matches Active\ngraphRevision?"}
    RevCheck -- "No" --> Stale["DISQUALIFIED /\nSTALE"]
    RevCheck -- "Yes" --> TtlCheck{"ttlSeconds\n> 0?"}
    TtlCheck -- "No" --> Expired["DISQUALIFIED /\nEXPIRED"]
    TtlCheck -- "Yes" --> Canonical["RFC 8785 SHA-256 Digest\n-> WORM Blob (worm_locked=true)"]
    Canonical --> AllDone{"Item QUALIFIED:\nAll Required Done?"}
    AllDone -- "Yes" --> Complete["COMPLETENESS=COMPLETE\nREADINESS=QUALIFIED"]
    AllDone -- "No" --> Partial["MISSING_REQUIRED\nREADINESS=UNKNOWN"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class AllDone,Complete coreStyle;
    class KindCheck advisoryStyle;
    class Reject,Stale,Expired,Partial denyStyle;
    class Canonical storageStyle;
```

---

## `AD-03`: Neo4j 58-Label Ontology Validation & Dependency Inspection (`S06`)
*Shows schema enforcement on every Neo4j write (`58` labels, `55` relationships, prohibited-key blocking) and how `UNCERTAIN` dependencies display dashed without implying causation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Ingest(["Topology Batch"]) --> Loop{"58 NodeLabels &\n55 RelTypes Valid?"}
    Loop -- "No" --> Deny422["Fail Fast 422\nONTOLOGY_VIOLATION"]
    Loop -- "Yes" --> PropCheck{"Prohibited Keys\nPresent?"}
    PropCheck -- "Yes" --> Deny422
    PropCheck -- "No" --> Persist["PG + Neo4j MERGE\n+ SHA-256 Revision"]
    Persist --> QueryUI["UX01 React Flow\nBFS (depth 1..3)"]
    QueryUI --> Toggle{"Show\nuncertain links?"}
    Toggle -- "True" --> Dashed["CONFIRMED Solid +\nUNCERTAIN Dashed"]
    Toggle -- "False" --> Solid["CONFIRMED Only"]
    Dashed & Solid --> Notice["Mandatory Non-Causation\nDisclaimer"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Loop coreStyle;
    class QueryUI advisoryStyle;
    class Deny422 denyStyle;
    class Persist storageStyle;
```

---

## `AD-04`: Correlation-Domain Path Certification (`P5`) & Report Issuance (`S07`)
*Checks whether primary and alternate failover paths share hidden single points of failure (`REGION`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`) and enforces dual independent human sign-off.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    subgraph P5["Lane 1 · P5 Path Independence"]
        PathStart(["Primary vs Alt\nPath Domains"]) --> Empty{"Either\nEmpty?"}
        Empty -- "Yes" --> UnknownPath["UNKNOWN"]
        Empty -- "No" --> Compare["Intersect 9 Domains\n(REGION..VENDOR)"]
        Compare --> Disjoint{"Zero\nOverlap?"}
        Disjoint -- "Yes" --> Cert["CERTIFIED"]
        Disjoint -- "No" --> Critical{"Shared IDP/KMS/\nREGION/DNS/DB?"}
        Critical -- "Yes" --> NotIndep["NOT_INDEPENDENT\n+ Witness Paths"]
        Critical -- "No" --> CondCert["CONDITIONALLY_\nCERTIFIED"]
    end

    subgraph RPT["Lane 2 · Independent Report Review"]
        ReportStart(["Review Assessment"]) --> Distinct{"Reviewer != Assessor\nAND != Owner?"}
        Distinct -- "No" --> Forbid["403 SELF_REVIEW_\nFORBIDDEN"]
        Distinct -- "Yes" --> Both{"Tech & Indep\nAPPROVED?"}
        Both -- "Yes" --> Issue["ISSUED +\nP1 RS256 Envelope"]
        Both -- "No" --> Draft["DRAFT_REVIEW_\nREQUIRED"]
    end

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Cert,CondCert,Distinct,Both,Issue coreStyle;
    class UnknownPath,Forbid,NotIndep denyStyle;
    class Compare,Critical storageStyle;
```

---

## `AD-05`: Continuous Core Control Rule Evaluation State Machine (`S05`)
*Transitions service risk state cleanly across `UNKNOWN`, `CRITICAL`, `ELEVATED`, `GUARDED`, and `NORMAL` using multi-layer telemetry thresholds without failing open when data is stale.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Eval(["Evaluate Signals"]) --> Telemetry{"Fresh &\nSLI Present?"}
    Telemetry -- "No" --> StateUnknown["UNKNOWN\n(Zero-Assumption)"]
    Telemetry -- "Yes" --> Sec{"Security Alert OR\nSLI < 75%?"}
    Sec -- "Yes" --> StateCrit["CRITICAL\n(SEC-AUTH-001 /\nAPP-ERR-002)"]
    Sec -- "No" --> Elev{"SLI < 95% OR\nCPU > 85% OR AI Drift?"}
    Elev -- "Yes" --> StateElev["ELEVATED\n(APP-ERR-001 /\nINF-SAT-001 / AI-SAF-001)"]
    Elev -- "No" --> Guard{"SLI <\n99.5%?"}
    Guard -- "Yes" --> StateGuard["GUARDED\n(APP-SLO-003)"]
    Guard -- "No" --> StateNorm["NORMAL"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class StateNorm coreStyle;
    class Elev advisoryStyle;
    class Sec triggerStyle;
    class StateUnknown,StateCrit denyStyle;
```

---

## `AD-06`: Pre-Execution `MaterialGraphDelta` (`P2`) & Bounded Recovery Activity (`S10`, `S11`)
*Verifies kill switches, live topology deltas, token bounds, and single-use nonces prior to execution, then runs the 8-layer P6 validation DAG against live `S03`/`S06`/`S05`/`S04`/`S10`/`S09`/synthetic HTTP probe feeds with automatic rollback compensation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Req(["Execute Approved\nProposal"]) --> Kill{"Kill Switch?"}
    Kill -- "Yes" --> AbortKS["409 KILL_\nSWITCH_ACTIVE"]
    Kill -- "No" --> Classify{"P2 Graph\nDelta Safe?"}
    Classify -- "WIDENING /\nINDETERMINATE" --> Inval["409 MATERIAL_GRAPH_\nDELTA_INVALIDATED"]
    Classify -- "IMMATERIAL /\nNARROWING" --> Bounds{"P3 Signature,\nAllowlist & Nonce OK?"}
    Bounds -- "Bad Scope" --> Block403["403 TARGET /\nAUDIENCE_MISMATCH"]
    Bounds -- "Replay" --> BlockReplay["409 NONCE_\nREPLAY_DETECTED"]
    Bounds -- "Valid" --> RunAdapter["Run ProviderActionAdapter\n(targetVersion)"]
    RunAdapter --> DAG["P6 8-Layer DAG\n(S03/S06/S05/S04/S10/S09 + Synthetic Probe)"]
    DAG --> Mandatory{"All Mandatory\nPassed?"}
    Mandatory -- "Yes" --> Done["SUCCEEDED"]
    Mandatory -- "No" --> Compensate["adapter.compensate(\npreviousVersion / compPlanId)\n-> COMPENSATED"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Classify,Bounds,DAG,Done coreStyle;
    class RunAdapter advisoryStyle;
    class AbortKS,Inval,Block403,BlockReplay,Compensate denyStyle;
```

---

## `AD-07`: Controlled Experiment Guardrails & Learning Closure Activity (`S12`, `S13`)
*Records caller-supplied telemetry or live chaos experiment runs inside nonproduction guardrails, automatically aborts if SLOs breach thresholds, and prevents post-incident learning items from closing without verified remediation artifacts.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Exp(["Start Experiment"]) --> Cap["Enforce maxBlastRadius\n& abortSloThreshold"]
    Cap --> Inject["Record [Caller-Supplied Telemetry]\n(infra/chaos for live injection)"]
    Inject --> CheckSlo{"observedSli <\nabortSloThreshold?"}
    CheckSlo -- "Yes" --> Abort["ABORTED_BY_GUARDRAIL"]
    CheckSlo -- "No" --> Complete["COMPLETED + Link\nLearningItem (S12)"]
    Abort --> Complete
    Complete --> HasDigest{"Verified Rule /\nRunbook SHA-256?"}
    HasDigest -- "No" --> BlockClose["409 VERIFICATION_\nREQUIRED (FR-LRN-002)"]
    HasDigest -- "Yes" --> Closed["CLOSED +\nOutbox Event"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Complete,HasDigest coreStyle;
    class Closed advisoryStyle;
    class Inject triggerStyle;
    class Abort,BlockClose denyStyle;
```

---

## `AD-08`: Solution-Specific Agent Advisors (`S09`) & Quantitative Shadow Isolation
*Demonstrates how AI advisors obey kill switches, prompt-injection firewalls, token caps, and blocking Critic dissent arbitration alongside the non-authoritative Section 10.5 quantitative shadow benchmark.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    subgraph ADV["Lane 1 · S09 Advisory Agents"]
        AdvStart(["Request Core\nAI Assistance"]) --> Gates{"Kill Switch ON,\nClean Prompt &\nBudget OK?"}
        Gates -- "Kill Off" --> FallbackCore["409 ADVISORY_\nDISABLED"]
        Gates -- "Injection" --> BlockInj["422 PROMPT_\nINJECTION_BLOCKED"]
        Gates -- "Over Cap" --> BlockBudget["429 BUDGET_\nEXHAUSTED"]
        Gates -- "Pass" --> Ground["GroundingService\nReads S04/S06/S07/S08"]
        Ground --> Mode{"Mode?"}
        Mode -- "Single-Turn" --> Draft["Grounded Draft +\nCritic Gaps"]
        Mode -- "3-Role Pipeline" --> Roles["EVIDENCE_READER ->\nPLANNER -> CRITIC (V4)"]
        Roles --> Arb["P7 DeterministicArbiter\nPreserves All Dissent"]
        Draft & Arb --> Human["Human Review Only\n(Never Clears Dissent)"]
    end

    subgraph QUANT["Lane 2 · S13 Quantitative Shadow"]
        QuantStart(["Sec 10.5 Shadow"]) --> Compute["Compute r(t+1), S(t),\nRCI(t), ER(t)"]
        Compute --> ShadowTag["SHADOW_NON_\nAUTHORITATIVE"]
    end

    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Gates,Ground,Mode,Roles,Arb,Compute,ShadowTag advisoryStyle;
    class FallbackCore,BlockInj,BlockBudget,Human denyStyle;
```

---

## Enterprise & Regulatory Compliance Activity Diagrams (`Phase E1–E4 Scope`)

## `AD-09`: PII/PHI/PAN Scrubbing, Data Residency Routing & WORM Retention (`REG-GDPR`, `REG-HIPAA`)
*Enforces regional residency matching, pre-storage redaction of sensitive personal/payment data, Neo4j prohibited-key checks, and immutable cloud Object Lock retention.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Ingest(["Raw Telemetry /\nTrace Span"]) --> RegionCheck{"Matches Tenant\nResidency?"}
    RegionCheck -- "No" --> DropCross["Reject Cross-Region\nEgress (GDPR)"]
    RegionCheck -- "Yes" --> Scrub["PII / PHI / PAN /\nSecret Scrubber"]
    Scrub --> GraphGuard{"Prohibited Key\nRemaining?"}
    GraphGuard -- "Yes" --> BlockGraph["Block Neo4j Write\n+ Log Violation"]
    GraphGuard -- "No" --> StoreS3["In-Region WORM\nObject Lock"]
    StoreS3 --> EraseCheck{"GDPR\nErasure?"}
    EraseCheck -- "Yes" --> CryptoShred["Destroy Tenant KMS\nKey (Crypto-Shred)"]
    EraseCheck -- "No" --> Retain["Retain Immutable\nAudit Window"]

    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class DropCross,BlockGraph denyStyle;
    class StoreS3,CryptoShred storageStyle;
```

---

## `AD-10`: Scheduled Neo4j Anti-Tamper Drift Reconciliation Activity (`FR-GPH-007`)
*Continuously compares live Neo4j subgraph checksums against authoritative PostgreSQL revisions, halting automated recovery whenever unauthorized graph drift is detected.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Cron(["S06 Reconciliation\nTick"]) --> LoadPG["Load Active PG\nSubgraph Digest"]
    LoadPG --> QueryNeo["Query Live Neo4j\nNode/Edge Digest"]
    QueryNeo --> Compare{"Digests\nMatch?"}
    Compare -- "Yes" --> Projected["Revision =\nPROJECTED"]
    Compare -- "No" --> Drifted["Revision = DRIFTED\n+ Security Alert"]
    Drifted --> AutoHeal{"Auto-Heal\nEnabled?"}
    AutoHeal -- "Yes" --> Reproject["Re-Project PG Truth\n-> Verify PROJECTED"]
    AutoHeal -- "No" --> Freeze["Block P2 Approvals &\nS11 Execution Until Synced"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Projected,Reproject coreStyle;
    class Drifted,AutoHeal triggerStyle;
    class Freeze denyStyle;
    class LoadPG,QueryNeo storageStyle;
```

---

## `AD-11`: CI/CD Quality, Golden LLM Regression & Supply-Chain Security Gate Activity (`US-04-05`, `US-08-06`, `REG-SSDF`, `REG-FEDRAMP`)
*Enforces multi-module Maven tests (PG17 + Neo4j 5.26), Python Chaos/ML tests, the Golden LLM Regression CI corpus (`golden-llm-report.json`), the 42-spec live-stack Playwright WCAG 2.2 AA gate, Gitleaks, CodeQL SAST, CycloneDX SBOM, Trivy, and Cosign provenance attestation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Push(["Commit / PR\nto main"]) --> Tests["8-Module Maven Verify\n(9 Reactor Artifacts)\n+ Golden LLM Report (US-04-05) + Pytest"]
    Tests --> E2E["42-Spec Live-Stack\nPlaywright + WCAG 2.2 AA\n(US-08-06)"]
    E2E --> Scans["Gitleaks Secrets +\nCodeQL SAST"]
    Scans --> SBOM["CycloneDX SBOM +\nTrivy CVE Scan"]
    SBOM --> HighCVE{"Gate Failure or\nCritical/High CVE?"}
    HighCVE -- "Yes" --> FailBuild["Block Pipeline &\nRemediation Ticket"]
    HighCVE -- "No" --> Cosign["Cosign Image Sign\n+ Push Provenance"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Cosign coreStyle;
    class HighCVE,FailBuild denyStyle;
    class Tests,E2E,Scans storageStyle;
```

---

## `AD-12`: Multi-Framework Common Control Crosswalk & External Assurance Room Activity (`S14`)
*Assembles cryptographically verified evidence across UACRF services, discloses any missing items explicitly, and publishes time-bound watermarked auditor bundles.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Request(["Generate\nCompliance Pack"]) --> Select["Select Crosswalk\n(SOC2/ISO/DORA/HIPAA/FedRAMP)"]
    Select --> Gather["Collect Artifacts\n(S01/S04/S07/S09/S12/SSDF)"]
    Gather --> Verify{"All Signatures &\nFreshness OK?"}
    Verify -- "No" --> Disclose["Explicit Missing-Control\nDisclosures (No Synthetic)"]
    Verify -- "Yes" --> Watermark["Bind Read-Only Watermarked\nTime-Bound Assurance Room"]
    Disclose --> Watermark
    Watermark --> AuditLog["Record Immutable\nAuditor Access Log"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    class Verify,Disclose coreStyle;
    class Select,Gather,Watermark,AuditLog advisoryStyle;
```

---

## `AD-13`: Four-Cloud Provider Onboarding, Workload Identity & Cross-Cloud Recovery Selection (`GCP`, `AWS`, `Azure`, `OCI`)
*Binds read-only federated identities across GCP, AWS, Azure, and OCI, monitors connector freshness, and validates failover independence across shared IdP, DNS, and KMS domains.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Connect(["Register Provider\nin S03"]) --> Bind["Bind Read-Only Auth\n(GCP SA / AWS IAM Role /\nAzure Managed ID / OCI Dynamic Grp)"]
    Bind --> Health{"Collection\nFresh?"}
    Health -- "No" --> Delayed["ATTENTION_NEEDED\n(Probes stay UNKNOWN)"]
    Health -- "Yes" --> Graph["Project Nodes & Domains\n(Neo4j 58 Labels)"]
    Graph --> SharedDom{"Alt Cloud Shares\nIdP, DNS, or KMS?"}
    SharedDom -- "Yes" --> NotIndep["NOT_INDEPENDENT\n(Mitigation Needed)"]
    SharedDom -- "No" --> Certified["Certify Cross-Cloud\nFailover Independence"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Certified coreStyle;
    class Delayed,NotIndep denyStyle;
    class Graph,SharedDom storageStyle;
```

---

## `AD-14`: Dual-Gated Keras 3 + Ray ML Training, Promotion Gate & Auto-Drift Demotion (`FR-ADP-001`, `FR-ADP-002`)
*Shows why customer ML training never surprises production: both toggles must be ON, synthetic training datasets are blocked, trained models start in `SHADOW`, promotion requires passing Brier/fairness/drift thresholds plus a second human approver, and live drift automatically demotes models back to `SHADOW`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    StartML(["Submit Keras 3 +\nRay Job"]) --> GateCheck{"Server Flag ON &\nTenant Toggle ON?"}
    GateCheck -- "No" --> FailClosed403["403 ML_TRAINING_\nDISABLED"]
    GateCheck -- "Yes" --> DataCheck{"Non-Synthetic &\nLive Data OK?"}
    DataCheck -- "No" --> Reject422["422 SYNTHETIC /\nLIVE_DATASET_REQUIRED"]
    DataCheck -- "Yes" --> Pipeline["Ray Data -> Ray Tune ->\nRay Train (Keras 3) -> Ray Serve"]
    Pipeline --> ShadowCard["ModelCard Created\nStage = SHADOW"]
    ShadowCard --> PromoteReq{"Distinct Approver &\nBrier<=0.12, Fair<=0.05,\nDrift<=0.15?"}
    PromoteReq -- "Self-Approval" --> DenySelf["403 SELF_APPROVAL_\nFORBIDDEN"]
    PromoteReq -- "Metric Fail" --> FailGate["409 PROMOTION_\nGATE_FAILED"]
    PromoteReq -- "Clean" --> Promoted["BOUNDED_AUTOMATION\n(Policy-Gated)"]
    Promoted --> DriftTick{"Live Drift\n> 0.15?"}
    DriftTick -- "Yes" --> AutoDemote["Auto-Demote -> SHADOW\n+ S05 Rule Fallback"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class ShadowCard,Promoted,AutoDemote coreStyle;
    class Pipeline advisoryStyle;
    class FailClosed403,Reject422,DenySelf,FailGate denyStyle;
```

---

## `AD-15`: Critical Sector Profile Binding & Dual-Approved `Learn -> Adapt` Workflow (`S02`, `S08`)
*Shows how sector autonomy ceilings (`Levels 0-4`) enforce mandatory dual approval on high-impact operations, and how post-incident adaptations (`POLICY_THRESHOLD`, `RUNBOOK`, `FAULT_DRILL`) require separation of duties (`reviewer != proposer`).*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    subgraph SEC["Lane 1 · Sector Ceiling Binding (S02)"]
        Bind(["Admin Select Sector\n(Fin/Health/Gov/Tel/En)"]) --> LevelCheck{"Level >= 3 &\n!dualApproval?"}
        LevelCheck -- "Yes" --> Block400["400 DUAL_APPROVAL_\nREQUIRED"]
        LevelCheck -- "No" --> SaveSector["Persist tenant_\nsector_profile (RLS)"]
    end

    subgraph ADP["Lane 2 · Closed-Loop Adaptation (S08)"]
        AdaptStart(["Propose Adaptation\non UX01 /knowledge"]) --> ValidType{"POLICY_THRESHOLD /\nRUNBOOK / FAULT_DRILL?"}
        ValidType -- "No" --> BlockType["400 INVALID_\nARTIFACT_TYPE"]
        ValidType -- "Yes" --> Proposed["Insert PROPOSED ->\nReviewer != Proposer?"]
        Proposed -- "No" --> DenySelf["403 SELF_APPROVAL_\nFORBIDDEN"]
        Proposed -- "Yes" --> Decided["APPROVED / REJECTED\n+ Outbox Event"]
    end

    classDef gateStyle fill:#fffbeb,stroke:#d97706,color:#78350f;
    classDef errStyle fill:#fff1f2,stroke:#e11d48,color:#881337;
    classDef okStyle fill:#ecfdf5,stroke:#059669,color:#064e3b;
    class LevelCheck,ValidType,Proposed gateStyle;
    class Block400,BlockType,DenySelf errStyle;
    class SaveSector,Decided okStyle;
```

---

## `AD-16`: Customer Journey Capability Binding, Impact Approval & Live Overview Rollup (`S02`, `S05`, `S07`, `S08`, `S14`)
*Shows how onboarding or promoted cloud services bind onto Customer Journey steps, pass two-person Business Impact approval, automatically record metering, and propagate risk, P5 SPOF posture, and live closed-loop telemetry onto `/control`, `/assess`, and Overview's `OperatingLandscapeMap`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '12px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 22, 'rankSpacing': 30, 'padding': 10, 'htmlLabels': true}}}%%
flowchart LR
    Intake(["Website /ops Promote\nor /setup Step 3"]) --> RegSvc["S02 Register Service/Agent\n+ Auto-Meter MTR-SVC"]
    RegSvc --> LinkCap["Bind REQUIRED Service/Agent\nto Ordered Journey Step"]
    LinkCap --> ImpactDraft["Author Impact Profile\n($/hr Loss + Population)"]
    ImpactDraft --> ReviewGate{"Distinct Reviewer\nApproved?"}
    ReviewGate -- "Self-Review" --> Block403["403 SELF_REVIEW_\nPROHIBITED"]
    ReviewGate -- "Approved" --> LiveRollup["Compute Worst-of Service Risk\n+ S06/S07 P5 SPOF Posture"]
    LiveRollup --> Surfaced["Surface Journey Exposure +\nLive OperatingLandscapeMap\non Overview, /control & /assess"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class RegSvc,LiveRollup,Surfaced coreStyle;
    class Intake,LinkCap,ImpactDraft advisoryStyle;
    class ReviewGate triggerStyle;
    class Block403 denyStyle;
```
