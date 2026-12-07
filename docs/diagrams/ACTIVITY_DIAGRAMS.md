# UACRF Activity Diagrams (Step-by-Step Decision Branches)

> **How to Read This Guide:** Activity diagrams work like **safety checklists or flowcharts**. Follow the arrows from top to bottom to see every yes/no rule, safety cutoff, and automatic undo branch inside UACRF.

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
| [`AD-11`](#ad-11-cicd-supply-chain-security--ssdf--slsa-gate-activity-reg-ssdf-reg-fedramp) | CI/CD SSDF Supply-Chain & Security Gate | `CI`, `Services` |
| [`AD-12`](#ad-12-multi-framework-common-control-crosswalk--external-assurance-room-activity-s14) | Compliance Crosswalk & Watermarked Rooms | `S14` |
| [`AD-13`](#ad-13-four-cloud-provider-onboarding-workload-identity--cross-cloud-recovery-selection-gcp-aws-azure-oci) | 4-Cloud Onboarding & Cross-Cloud Failover | `S03`, `S07` |
| [`AD-14`](#ad-14-dual-gated-keras-3--ray-ml-training-promotion-gate--auto-drift-demotion-fr-adp-001-fr-adp-002) | Dual-Gated Keras 3 + Ray ML & Drift Demotion | `S08`, `ml-trainer` |
| [`AD-15`](#ad-15-critical-sector-profile-binding--dual-approved-learn--adapt-workflow-s02-s08) | Sector Profile Ceilings & `Learn -> Adapt` Gate | `S02`, `S08`, `UX01` |

---

## `AD-01`: Unified UACRF Lifecycle (`Assess -> Control -> Recover -> Evidence -> Learn`)
*Walks through the complete loop from telemetry arriving to verified learning closure after an incident.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Start([Ingest Telemetry & Topology]) --> Mode{"Telemetry Provenance?"}
    Mode -- "LIVE_ADAPTER" --> CollectLive["Collect AWS / GCP / Azure / OCI / OTel"]
    Mode -- "SAMPLE_LOCAL" --> CollectSample["Generate SAMPLE_ONLY Lab Scenario"]
    CollectLive --> Project["S06 Validate 58 Labels / 55 Rels & Project to Neo4j"]
    CollectSample --> Project
    Project --> Qualify["S04 Evidence Qualification Engine"]
    Qualify --> Assess["S07 Journey Assessment & P5 Path Independence"]
    Assess --> Control["S05 Continuous Core Rule Engine"]
    Control --> Risk{"RiskState"}
    Risk -- "NORMAL / UNKNOWN" --> Monitor["Continue Monitoring & Flag Gaps"]
    Risk -- "ELEVATED / CRITICAL" --> Proposal["S10 Create Reversible Recovery Proposal & Evaluate OPA"]
    Proposal --> Approval{"Independent Approval & P2 Delta Safe?"}
    Approval -- "No" --> Hold["Block Execution & Require Re-review"]
    Approval -- "Yes" --> Exec["S11 P3 Bounded Adapter Execution + P6 8-Layer Validation"]
    Exec --> Valid{"Mandatory Probes Passed?"}
    Valid -- "Yes" --> Learn["S12 Learning Closure Verified + Seal P1 Envelope"]
    Valid -- "No" --> Comp["Execute Bounded Compensation -> COMPENSATED"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Qualify,Assess,Control,Proposal,Approval coreStyle;
    class Exec,Learn advisoryStyle;
    class CollectSample triggerStyle;
    class Hold,Comp denyStyle;
    class Project storageStyle;
```

---

## AD-02: Deterministic Evidence Qualification & `No-Synthetic-Fallback` Activity (`S04`)
*Illustrates how `S04` rejects documentation or LLM summaries as proof of operational readiness, locks empirical evidence into WORM storage, and leaves gaps explicitly `UNKNOWN`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Submit([Submit Evidence Item]) --> KindCheck{"sourceKind is KNOWLEDGE_DOC, ADVISORY_DRAFT, RUNBOOK, or LLM_SUMMARY?"}
    KindCheck -- "Yes" --> Reject["Reject 422 SYNTHETIC_FALLBACK_FORBIDDEN"]
    Reject --> KeepUnknown["Keep Missing Probe UNKNOWN & Package MISSING_REQUIRED"]
    KindCheck -- "No" --> RevCheck{"Matches Active graphRevision?"}
    RevCheck -- "No" --> Stale["Mark DISQUALIFIED / STALE"]
    RevCheck -- "Yes" --> TtlCheck{"ttlSeconds > 0?"}
    TtlCheck -- "No" --> Expired["Mark DISQUALIFIED / EXPIRED"]
    TtlCheck -- "Yes" --> Canonical["Compute RFC 8785 Canonical SHA-256 Digest"]
    Canonical --> Worm["Persist WORM Object Blob (worm_locked = true)"]
    Worm --> UpdateItem["Mark Item QUALIFIED / CURRENT"]
    UpdateItem --> AllDone{"All Required Items QUALIFIED?"}
    AllDone -- "Yes" --> Complete["Package COMPLETENESS = COMPLETE / READINESS = QUALIFIED"]
    AllDone -- "No" --> Partial["Package Remains MISSING_REQUIRED / READINESS = UNKNOWN"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class UpdateItem,AllDone,Complete coreStyle;
    class KindCheck advisoryStyle;
    class Reject,KeepUnknown,Stale,Expired,Partial denyStyle;
    class Worm storageStyle;
```

---

## AD-03: Neo4j 58-Label Ontology Validation & Dependency Inspection (`S06`)
*Shows schema enforcement on every Neo4j write (`58` labels, `55` relationships, prohibited-key blocking) and how `UNCERTAIN` dependencies display dashed without implying causation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Ingest([Receive Topology Batch]) --> Loop{"Validate Each Edge"}
    Loop --> LabelCheck{"Source & Target in 58 Canonical NodeLabels?"}
    LabelCheck -- "No" --> Deny422["Fail Fast 422 ONTOLOGY_VIOLATION"]
    LabelCheck -- "Yes" --> RelCheck{"Relationship in 55 Canonical Types?"}
    RelCheck -- "No" --> Deny422
    RelCheck -- "Yes" --> PropCheck{"Any Prohibited Property Keys?"}
    PropCheck -- "Yes" --> Deny422
    PropCheck -- "No" --> Persist["Dual-Write Postgres + Neo4j MERGE & Publish SHA-256 Revision"]
    Persist --> QueryUI["UX01 Cytoscape Bounded BFS (depth 1..3)"]
    QueryUI --> Toggle{"Show uncertain links?"}
    Toggle -- "True" --> Dashed["Render CONFIRMED Solid + UNCERTAIN Dashed"]
    Toggle -- "False" --> Solid["Render CONFIRMED Only"]
    Dashed --> Notice["Show Mandatory Non-Causation Disclaimer"]
    Solid --> Notice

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

## AD-04: Correlation-Domain Path Certification (`P5`) & Report Issuance (`S07`)
*Checks whether primary and alternate failover paths share hidden single points of failure (`REGION`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`) and enforces dual independent human sign-off.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    PathStart([Inspect Primary vs Alternate Path Domains]) --> Empty{"Either Domain Map Empty?"}
    Empty -- "Yes" --> UnknownPath["Status = UNKNOWN"]
    Empty -- "No" --> Compare["Intersect REGION, ZONE, CLUSTER, IDP, KMS_KEY, DNS, DATA_STORE, VENDOR"]
    Compare --> Disjoint{"Zero Shared Domains?"}
    Disjoint -- "Yes" --> Cert["Status = CERTIFIED"]
    Disjoint -- "No" --> Critical{"Shared IDP, KMS_KEY, REGION, DNS, or DATA_STORE?"}
    Critical -- "Yes" --> NotIndep["Status = NOT_INDEPENDENT + Witness Paths"]
    Critical -- "No" --> CondCert["Status = CONDITIONALLY_CERTIFIED"]

    ReportStart([Independent Assessment Review]) --> Distinct{"Reviewer != Assessor AND Reviewer != Service Owner?"}
    Distinct -- "No" --> Forbid["Reject 403 SELF_REVIEW_FORBIDDEN"]
    Distinct -- "Yes" --> Both{"Technical & Independent Reviews APPROVED?"}
    Both -- "Yes" --> Issue["Mark Report ISSUED & Allow P1 RS256 Envelope Seal"]
    Both -- "No" --> Draft["Keep Report DRAFT_REVIEW_REQUIRED"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Cert,CondCert,Distinct,Both,Issue coreStyle;
    class UnknownPath,Forbid denyStyle;
    class Compare,Critical storageStyle;
```

---

## AD-05: Continuous Core Control Rule Evaluation State Machine (`S05`)
*Transitions service risk state cleanly across `UNKNOWN`, `CRITICAL`, `ELEVATED`, `GUARDED`, and `NORMAL` using multi-layer telemetry thresholds without failing open when data is stale.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Eval([Evaluate Service Signals]) --> Telemetry{"Telemetry Fresh & SLI Present?"}
    Telemetry -- "No" --> StateUnknown["RiskState = UNKNOWN (Never Fail Open to NORMAL)"]
    Telemetry -- "Yes" --> Sec{"Security Alert Active OR SLI < 75%?"}
    Sec -- "Yes" --> StateCrit["RiskState = CRITICAL (SEC-AUTH-001 / APP-ERR-002)"]
    Sec -- "No" --> Elev{"SLI < 95% OR CPU > 85% OR AI Drift Flagged?"}
    Elev -- "Yes" --> StateElev["RiskState = ELEVATED (APP-ERR-001 / INF-SAT-001 / AI-SAF-001)"]
    Elev -- "No" --> Guard{"SLI < 99.5% Target?"}
    Guard -- "Yes" --> StateGuard["RiskState = GUARDED (APP-SLO-003)"]
    Guard -- "No" --> StateNorm["RiskState = NORMAL"]

    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Elev advisoryStyle;
    class Sec triggerStyle;
    class StateUnknown,StateCrit denyStyle;
```

---

## AD-06: Pre-Execution `MaterialGraphDelta` (`P2`) & Bounded Recovery Activity (`S10`, `S11`)
*Verifies kill switches, live topology deltas, token bounds, and single-use nonces prior to execution, then runs the 8-layer P6 validation DAG with automatic rollback compensation on probe failure.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Req([Authorize & Execute Approved Proposal]) --> Kill{"Kill Switch Active?"}
    Kill -- "Yes" --> AbortKS["Block 409 KILL_SWITCH_ACTIVE"]
    Kill -- "No" --> Classify["P2 MaterialGraphDeltaClassifier"]
    Classify --> Delta{"Delta Classification"}
    Delta -- "WIDENING / TARGET_CHANGING / FALLBACK_CHANGING / INDETERMINATE" --> Inval["Abort 409 MATERIAL_GRAPH_DELTA_INVALIDATED"]
    Delta -- "IMMATERIAL / NARROWING" --> Bounds{"P3 Signature, Expiry, Audience, Target Allowlist Valid?"}
    Bounds -- "No" --> Block403["Reject 403 TARGET_SUBSTITUTION / AUDIENCE_MISMATCH"]
    Bounds -- "Yes" --> Nonce{"Atomic Single-Use Nonce Insert Succeeded?"}
    Nonce -- "No" --> BlockReplay["Reject 409 NONCE_REPLAY_DETECTED"]
    Nonce -- "Yes" --> RunAdapter["Run ProviderActionAdapter (e.g. KubernetesLocalRollbackAdapter)"]
    RunAdapter --> DAG["Run P6 8-Layer Validation DAG (S05 Eval + S04 Evidence + Synthetic Probe URL)"]
    DAG --> Mandatory{"All Mandatory Layers Passed?"}
    Mandatory -- "Yes" --> Done["Workflow State = SUCCEEDED"]
    Mandatory -- "No" --> Compensate["Run adapter.compensate(previousVersion / compPlanId) -> COMPENSATED"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Classify,Bounds,Nonce,DAG,Done coreStyle;
    class RunAdapter advisoryStyle;
    class AbortKS,Inval,Block403,BlockReplay,Compensate denyStyle;
```

---

## AD-07: Controlled Experiment Guardrails & Learning Closure Activity (`S12`, `S13`)
*Runs bounded fault injection inside nonproduction guardrails, automatically aborts if SLOs breach thresholds, and prevents post-incident learning items from closing without verified remediation artifacts.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Exp([Start Controlled Fault Experiment]) --> Cap["Enforce maxBlastRadius & abortSloThreshold"]
    Cap --> Inject["Record Caller-Supplied Telemetry (infra/chaos for live injection)"]
    Inject --> CheckSlo{"observedSli < abortSloThreshold?"}
    CheckSlo -- "Yes" --> Abort["Auto-Abort: ABORTED_BY_GUARDRAIL"]
    CheckSlo -- "No" --> Complete["Complete Safely: COMPLETED"]
    Complete --> Learning["Create Post-Incident LearningItem (S12)"]
    Abort --> Learning
    Learning --> CloseAttempt["Attempt to Close LearningItem"]
    CloseAttempt --> HasDigest{"Verified Rule / Runbook / Test SHA-256 Provided?"}
    HasDigest -- "No" --> BlockClose["Block Closure 409 VERIFICATION_REQUIRED (FR-LRN-002)"]
    HasDigest -- "Yes" --> Closed["Mark LearningItem CLOSED + Emit Outbox Event"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Complete,HasDigest coreStyle;
    class Learning,CloseAttempt,Closed advisoryStyle;
    class Inject triggerStyle;
    class Cap,CheckSlo,Abort,BlockClose denyStyle;
```

---

## AD-08: Solution-Specific Agent Advisors (`S09`) & Quantitative Shadow Isolation
*Demonstrates how AI advisors obey kill switches, prompt-injection firewalls, token caps, and blocking Critic dissent arbitration alongside the non-authoritative Section 10.5 quantitative shadow benchmark.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    AdvStart([Request Core Agent Assistance]) --> Enabled{"Advisory Kill Switch Enabled?"}
    Enabled -- "No" --> FallbackCore["Return 409 ADVISORY_DISABLED (Human Core Flow Continues)"]
    Enabled -- "Yes" --> InjectScan{"Matches Prompt Injection Pattern?"}
    InjectScan -- "Yes" --> BlockInj["Block 422 PROMPT_INJECTION_BLOCKED"]
    InjectScan -- "No" --> Budget{"tokensUsed + est <= maxTokenBudget?"}
    Budget -- "No" --> BlockBudget["Reject 429 BUDGET_EXHAUSTED"]
    Budget -- "Yes" --> Ground["AdvisoryContextGroundingService Reads Live S04/S06/S07/S08 Feeds"]
    Ground --> Mode{"Coordinated 3-Role Pipeline or Single-Turn?"}
    Mode -- "Single-Turn" --> Draft["Synthesize Grounded Draft + Live Citations + Critic Gaps"]
    Mode -- "3-Role Pipeline" --> Roles["Admit 3-Step Ledger -> EVIDENCE_READER -> RECOVERY_PLANNER -> ADVERSARIAL_CRITIC"]
    Roles --> Arb["P7 DeterministicArbiter Sorts Proposals Canonically"]
    Draft --> Human
    Arb --> Preserve["Preserve All Dissenting Agent IDs (suppressedAnyDissent = false)"]
    Preserve --> Human["Human Reviews Draft (REJECT / KEEP / EDIT)"]
    Human --> GuardNote["Draft edits never clear dissent or qualify missing probes"]

    QuantStart([Paper Section 10.5 Quantitative Shadow Model]) --> Compute["Compute r(t+1), systemicRisk S(t), RCI(t), EffectiveResilience ER(t)"]
    Compute --> ShadowTag["Publish as SHADOW_NON_AUTHORITATIVE (Never overrides Core Safety Gates)"]

    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Enabled,Ground,Mode,Roles,Arb,Preserve,GuardNote advisoryStyle;
    class FallbackCore,BlockInj,BlockBudget,Draft,Human denyStyle;
```


---

## Enterprise & Regulatory Compliance Activity Diagrams (`Phase E1–E4 Scope`)

## AD-09: PII/PHI/PAN Scrubbing, Data Residency Routing & WORM Retention (`REG-GDPR`, `REG-HIPAA`)
*Enforces regional residency matching, pre-storage redaction of sensitive personal/payment data, Neo4j prohibited-key checks, and immutable cloud Object Lock retention.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Ingest([Raw Telemetry or Trace Span Received]) --> RegionCheck{"Matches Tenant Residency Region?"}
    RegionCheck -- "No" --> DropCross["Reject Cross-Region Egress (GDPR Residency)"]
    RegionCheck -- "Yes" --> Scrub["Run PII / PHI / PAN / Secret Scrubber"]
    Scrub --> GraphGuard{"Any Prohibited Key Remaining?"}
    GraphGuard -- "Yes" --> BlockGraph["Block Neo4j Write + Log Violation"]
    GraphGuard -- "No" --> StoreS3["Write Payload to In-Region S3 Object Lock (WORM)"]
    StoreS3 --> EraseCheck{"GDPR Deletion Request?"}
    EraseCheck -- "Yes" --> CryptoShred["Destroy Tenant KMS Data Key (Crypto-Shredding)"]
    EraseCheck -- "No" --> Retain["Retain Immutable Audit Window"]

    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class DropCross,BlockGraph denyStyle;
    class StoreS3,CryptoShred storageStyle;
```

---

## AD-10: Scheduled Neo4j Anti-Tamper Drift Reconciliation Activity (`FR-GPH-007`)
*Continuously compares live Neo4j subgraph checksums against authoritative PostgreSQL revisions, halting automated recovery whenever unauthorized graph drift is detected.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Cron([Scheduled Reconciliation Tick in S06]) --> LoadPG["Load Active Subgraph Manifest Digest from PostgreSQL"]
    LoadPG --> QueryNeo["Query Live Node & Edge Digest from Neo4j Cluster"]
    QueryNeo --> Compare{"Digests Match?"}
    Compare -- "Yes" --> Projected["Mark Revision State = PROJECTED"]
    Compare -- "No" --> Drifted["Mark Revision State = DRIFTED & Emit Security Alert"]
    Drifted --> Freeze["Block P2 Graph Delta Approval & S11 Executions Until Re-Reconciled"]

    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Drifted triggerStyle;
    class Freeze denyStyle;
    class LoadPG,QueryNeo storageStyle;
```

---

## AD-11: CI/CD Supply-Chain Security & SSDF / SLSA Gate Activity (`REG-SSDF`, `REG-FEDRAMP`)
*Enforces automated secret scanning, CodeQL SAST, CycloneDX SBOM generation, Trivy vulnerability checks, and Cosign provenance attestation on every build.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Push([Commit / PR to main]) --> Tests["Run Maven Reactor + PG17 & Neo4j 5.26 Testcontainers"]
    Tests --> Secrets["Run Gitleaks Secret Scan"]
    Secrets --> SAST["Run CodeQL Static Analysis"]
    SAST --> SBOM["Generate CycloneDX SBOM & Run Trivy Container CVE Scan"]
    SBOM --> HighCVE{"Critical or High Unpatched CVE Found?"}
    HighCVE -- "Yes" --> FailBuild["Block Pipeline & Open Remediation Ticket"]
    HighCVE -- "No" --> Cosign["Sign Container Image Digest with Cosign & Push Provenance"]

    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class HighCVE,FailBuild denyStyle;
    class Tests storageStyle;
```

---

## AD-12: Multi-Framework Common Control Crosswalk & External Assurance Room Activity (`S14`)
*Assembles cryptographically verified evidence across UACRF services, discloses any missing items explicitly, and publishes time-bound watermarked auditor bundles.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Request([Generate Customer / Auditor Compliance Pack]) --> Select["Select Crosswalk (SOC 2 / ISO 27001 / DORA / ISO 42001 / HIPAA / FedRAMP)"]
    Select --> Gather["Collect Immutable Artifacts from S01, S04, S07 (P1), S09 (P7), S12, CI SSDF"]
    Gather --> Verify{"All Mandatory Signatures & Freshness Valid?"}
    Verify -- "No" --> Disclose["Include Explicit Missing-Control Disclosures (No Synthetic Fallback)"]
    Verify -- "Yes" --> Watermark["Bind Read-Only Watermarked Time-Limited Assurance Room"]
    Disclose --> Watermark
    Watermark --> AuditLog["Record Immutable Auditor Access Trail"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    class Verify,Disclose coreStyle;
    class Select,Gather,Watermark,AuditLog advisoryStyle;
```


---

## AD-13: Four-Cloud Provider Onboarding, Workload Identity & Cross-Cloud Recovery Selection (`GCP`, `AWS`, `Azure`, `OCI`)
*Binds read-only federated identities across GCP, AWS, Azure, and OCI, monitors connector freshness, and validates failover independence across shared IdP, DNS, and KMS domains.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Connect([Register Cloud Provider Connection in S03]) --> Provider{"Select Provider"}
    Provider -- "GCP" --> BindGCP["Bind Read-Only GCP Service Account & Asset Inventory API"]
    Provider -- "AWS" --> BindAWS["Bind Cross-Account Read-Only IAM Role (Config / CloudWatch)"]
    Provider -- "Azure" --> BindAZ["Bind Read-Only Entra Managed Identity (Resource Graph / Monitor)"]
    Provider -- "OCI" --> BindOCI["Bind Read-Only OCI IAM Dynamic Group / Policy (Search / APM / Cloud Guard)"]

    BindGCP & BindAWS & BindAZ & BindOCI --> Health{"Collection Fresh & Healthy?"}
    Health -- "No" --> Delayed["Flag Connector ATTENTION_NEEDED (Keep Missing Probes UNKNOWN)"]
    Health -- "Yes" --> Graph["Project Nodes & Correlation Domains to Neo4j (58 Labels)"]
    Graph --> PathCheck["Evaluate P5 Primary vs Alternate Cloud Recovery Path"]
    PathCheck --> SharedDom{"Alternate Cloud Shares IdP, DNS, or KMS Domain?"}
    SharedDom -- "Yes" --> NotIndep["Classify NOT_INDEPENDENT (Require Mitigation Plan)"]
    SharedDom -- "No" --> Certified["Certify Cross-Cloud Failover (e.g. GCP <-> AWS <-> OCI <-> Azure)"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class PathCheck,Certified coreStyle;
    class Delayed denyStyle;
    class Graph,SharedDom storageStyle;
```

---

## `AD-14`: Dual-Gated Keras 3 + Ray ML Training, Promotion Gate & Auto-Drift Demotion (`FR-ADP-001`, `FR-ADP-002`)
*Shows why customer ML training never surprises production: both toggles must be ON, synthetic training datasets are blocked, trained models start in `SHADOW`, promotion requires passing Brier/fairness/drift thresholds plus a second human approver, and live drift automatically demotes models back to `SHADOW`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    StartML([Submit Keras 3 + Ray Training Job]) --> GateCheck{"Server Flag ON AND Tenant Toggle ON?"}
    GateCheck -- "No" --> FailClosed403["Reject 403 ML_TRAINING_DISABLED"]
    GateCheck -- "Yes" --> DataCheck{"Non-Synthetic Dataset Reference?"}
    DataCheck -- "No" --> Reject422["Reject 422 SYNTHETIC_FALLBACK_FORBIDDEN"]
    DataCheck -- "Yes" --> Pipeline["Run Ray Data -> Ray Tune -> Ray Train (Keras 3) -> Ray Serve"]
    Pipeline --> ShadowCard["Register ModelCard in SHADOW Stage (No Production Power)"]
    ShadowCard --> PromoteReq{"Request Promotion to BOUNDED_AUTOMATION?"}
    PromoteReq -- "Reviewer == Owner" --> DenySelf["Reject 403 SELF_APPROVAL_FORBIDDEN"]
    PromoteReq -- "Brier > 0.12 or Fairness > 0.05 or Drift > 0.15" --> FailGate["Reject 409 PROMOTION_GATE_FAILED (Keep SHADOW)"]
    PromoteReq -- "All Metrics Clean + Distinct Approver" --> Promoted["Stage = BOUNDED_AUTOMATION (Policy-Gated)"]
    Promoted --> DriftTick{"Live Drift Check > 0.15?"}
    DriftTick -- "Yes" --> AutoDemote["Auto-Demote Back to SHADOW + Fall Back to S05 Rules"]
    DriftTick -- "No" --> Promoted

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class ShadowCard,AutoDemote coreStyle;
    class Pipeline advisoryStyle;
    class FailClosed403,Reject422,DenySelf,FailGate denyStyle;
```

---

## `AD-15`: Critical Sector Profile Binding & Dual-Approved `Learn -> Adapt` Workflow (`S02`, `S08`)
*Shows how sector autonomy ceilings (`Levels 0-4`) enforce mandatory dual approval on high-impact operations, and how post-incident adaptations (`POLICY_THRESHOLD`, `RUNBOOK`, `FAULT_DRILL`) require separation of duties (`reviewer != proposer`).*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Bind(["Admin Opens UX01 /settings/admin-suite"]) --> SectorPick{"Select Sector Profile\n(Finance · Healthcare · Gov · Telecom · Energy)"}
    SectorPick --> LevelCheck{"maxAutonomyLevel >= 3 AND !requiresDualApproval?"}
    LevelCheck -- "Yes" --> Block400["Reject 400 DUAL_APPROVAL_REQUIRED"]
    LevelCheck -- "No" --> SaveSector["Persist tenant_sector_profile (PostgreSQL RLS)"]
    SaveSector --> AdaptStart(["Propose Adaptation on UX01 /knowledge"])
    AdaptStart --> ValidType{"Artifact Type in\nPOLICY_THRESHOLD | RUNBOOK | FAULT_DRILL?"}
    ValidType -- "No" --> BlockType["Reject 400 INVALID_ARTIFACT_TYPE"]
    ValidType -- "Yes" --> Proposed["Insert adaptation_proposal (Status = PROPOSED)"]
    Proposed --> Review{"Reviewer == Proposer?"}
    Review -- "Yes" --> DenySelf["Reject 403 SELF_APPROVAL_FORBIDDEN"]
    Review -- "No" --> Decided["Mark APPROVED / REJECTED + Emit Outbox Event"]

    classDef gateStyle fill:#fffbeb,stroke:#d97706,color:#78350f;
    classDef errStyle fill:#fff1f2,stroke:#e11d48,color:#881337;
    classDef okStyle fill:#ecfdf5,stroke:#059669,color:#064e3b;
    class SectorPick,LevelCheck,ValidType,Review gateStyle;
    class Block400,BlockType,DenySelf errStyle;
    class SaveSector,Proposed,Decided okStyle;
```
