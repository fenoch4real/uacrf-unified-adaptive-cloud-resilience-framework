# UACRF System Architecture Overview (Multi-Cloud & Enterprise Compliance)

> **In Plain English:** Think of UACRF like an airport air-traffic control tower. Inside a **Spring Modulith `control-core` (`:8082`)** core plus **three isolated trust-boundary pods** (`S03` Discovery `:8084`, `S11` Recovery `:8090`, `S09` Advisory `:8092`), each module has one clear job—watching incoming weather (`S03`), checking whether instruments are trustworthy (`S04`), maintaining the live runway map (`S06`), watching safety limits (`S05`/`S07`), requiring two-person clearance before moving traffic (`S10`), verifying the runway is actually clear after a move (`S11`), and locking every black-box recording (`S14`). Optional AI advisors (`S09`) and ML forecasters (`ml-trainer`) only suggest improvements; they can **never** grab the controls directly.

## 1. Enterprise Spring Modulith & Polyglot Authority Architecture

![UACRF Polyglot Control Plane Blueprint](../assets/uacrf-control-plane-blueprint.svg)

---

## 2. How Cloud Provider Systems Integrate (`GCP`, `AWS`, `Azure`, `OCI`)

UACRF integrates cleanly across all four hyperscalers without vendor lock-in through strict **Read-Only Discovery SPI (`TelemetryAdapter`)**, **Bounded Action SPI (`ProviderActionAdapter`)**, **Cloud WORM Object Lock**, **Federated Workload Identity**, and **Cross-Cloud Correlation Domains (`P5`)**:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    subgraph GCP["Google Cloud Platform (GCP)"]
        GCP_INV["Cloud Asset Inventory & Cloud Monitoring / Trace"]
        GCP_RUN["GKE / Cloud Run / GCE"]
        GCP_SEC["GCP IAM Service Account + Cloud KMS + GCS Bucket Lock"]
    end

    subgraph AWS["Amazon Web Services (AWS)"]
        AWS_INV["AWS Config & CloudWatch / X-Ray"]
        AWS_RUN["EKS / ECS / Lambda"]
        AWS_SEC["AWS IAM AssumeRole + AWS KMS + S3 Object Lock"]
    end

    subgraph AZ["Microsoft Azure"]
        AZ_INV["Azure Resource Graph & Azure Monitor"]
        AZ_RUN["AKS / Container Apps / Azure ML"]
        AZ_SEC["Entra Managed Identity + Key Vault + Immutable Blob"]
    end

    subgraph OCI["Oracle Cloud Infrastructure (OCI)"]
        OCI_INV["OCI Resource Search, Cloud Guard & OCI Monitoring / APM"]
        OCI_RUN["OKE (Container Engine) / OCI Functions / OCI GenAI"]
        OCI_SEC["OCI IAM Dynamic Group + OCI Vault (HSM) + Object Storage Retention"]
    end

    GCP_INV & AWS_INV & AZ_INV & OCI_INV -->|"Read-Only Federated Telemetry & PII Scrubber"| S03["S03 Discovery SPI (:8084)"]
    S03 --> S04["S04 Evidence Engine (control-core :8082)"]
    S04 -->|"WORM Archive"| GCP_SEC & AWS_SEC & AZ_SEC & OCI_SEC
    S03 --> S06["S06 Neo4j Topology & P5 Domains (control-core :8082)"]
    S11["S11 Recovery Orchestrator P3/P6 (:8090)"] -.->|"Single-Use RS256 Token + Nonce"| GCP_RUN & AWS_RUN & AZ_RUN & OCI_RUN

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class S03,S04,S11 coreStyle;
    class AWS_INV,AZ_RUN advisoryStyle;
    class GCP_SEC,AWS_SEC,AZ_SEC,OCI_SEC,S06 storageStyle;
```

## 3. Polyglot Data & Compliance Authority Boundaries

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    PG["PostgreSQL + RLS (Catalog, Rules, Approvals, Nonces, Outbox)"] -->|Atomic Outbox Event| Relay["Outbox Relay -> Kafka/Redpanda"]
    Relay -->|Idempotent MERGE + Revision Seal| NEO["Neo4j (58 Labels / 55 Rel Types, No PII/Secrets)"]
    NEO -->|GraphRevision + Subgraph Digest| Decisions["S07 Assess / S10 Policy / S06 Drift Scanner"]
    PG -->|WORM Object Lock Retention| S3["Multi-Cloud WORM Buckets (S3 / GCS / Azure / OCI)"]
    S14["S14 Crosswalk Engine\n(13 Frameworks · 15 Controls)"] --> S3
    S14 --> PG

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Decisions coreStyle;
    class S14 advisoryStyle;
    class PG,Relay,NEO,S3 storageStyle;
```

## 4. Ecosystem Boundary: Public Website (`uacrf-website`), 6 Sector Profiles & Closed-Loop Adapt (`S02`/`S08`)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    Visitor["Prospective Buyer / Security Reviewer"] --> WEB["uacrf-website (Next.js Light Theme :3000)\n/guide · Landscape · 2-Axis Readiness Check · 13 Crosswalks"]
    WEB -->|"Intake Form"| SQLite[("SQLite Ticket & Message Thread DB\n/request · /track · /ops")]
    SQLite -->|"Promotion Bridge (s14-bridge.ts -> :8080)"| S14_Promo["S14 Engagement Lifecycle + S02 Critical Journey Seeding (control-core :8082)"]

    Admin["Authenticated Tenant Admin"] -->|"OIDC Bearer JWT"| EDGE2["EDGE01 API Gateway (:8080)\n+ UX01 Product Portal (:8081)"]
    EDGE2 -->|"PUT /v1/sectors/profile + /rollups"| S02_Sec["S02 Catalog & SectorProfileService (control-core :8082)\nFinance · Healthcare · Gov · Telecom · Energy · Enterprise"]
    EDGE2 -->|"POST /v1/adaptations/*"| S08_Adapt["S08 AdaptationLifecycleService (control-core :8082)\nDual-Approved Thresholds · Runbooks · Drills"]
    S02_Sec -->|"Autonomy Ceilings (0-4) & Dual Approval"| Rules["S05/S10 Deterministic Control & OPA Gate"]

    classDef webStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef storeStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class WEB,S08_Adapt webStyle;
    class EDGE2,S02_Sec,Rules,S14_Promo coreStyle;
    class SQLite storeStyle;
```

### Public Website Design Principles (`uacrf-website` on `:3000`)

- **Plain-English Public Vocabulary:** Customer-facing routes (`/`, `/platform`, `/guide`, `/trust`, `/request`, `/track`) avoid exposing internal repository identifiers (`S01`–`S14`, `P1`–`P7`, `Appendix A`) as opaque jargon, speaking directly in verifiable engineering outcomes (`9-Domain Path Proof`, `Two-Person Policy Gate`, `8-Layer Probe & Auto-Undo`, `WORM Vault & OSCAL 1.1.2`).
- **2-Axis Structural Readiness Check (`/#readiness-check`):** Instead of arbitrary percentage weights, the interactive homepage diagnostic separates **Axis 1 · Failover Safety** (`CRITICAL EXPOSURE` / `ELEVATED EXPOSURE` / `SELF-REPORTED READY` across `Path Isolation`, `Dual Custody`, and `8-Layer Probe`) from **Axis 2 · Audit Evidence** (`MANUAL AUDIT OVERHEAD` vs. `AUTOMATED PROOF READY`). Unchecked controls explicitly remain marked **`Self-Reported`** until empirically verified in a read-only pilot, matching `ADR-002` and `S05` zero-assumption design.
- **Interactive Guide & Chaos Playbook (`/guide`):** Provides a 6-pillar plain-English overview, synced architecture landscape plates (`Ecosystem Loop`, `Control Plane`, `Zero-Trust & 4-Cloud`, `Chaos Sandbox`), Docker/Helm setup instructions, and single-command runners across Northstar Checkout, AWS Retail Store, GCP Online Boutique, and Azure AKS Store Demo.

---

## 4b. AI Agents (`S09`, `AWL`) & ML (`S08` + `MLT01`) Boundary Architecture (`ADR-002`)

UACRF cleanly separates **three distinct AI/ML concerns** so intelligence accelerates triage without ever acquiring production actuation power:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    subgraph AWL["1. Customer AI Agent Workloads (AWL)"]
        AWL_REG["S02 Catalog + S06 Agent Edges\n+ S04 6-Aspect Evidence + S05 AI Rules"]
    end

    subgraph S09B["2. Solution-Specific Advisory Agents (S09 :8092)"]
        GND["AdvisoryContextGroundingService\nRead-Only S04/S06/S07/S08"]
        MODES["Single-Turn (/runs)\nOR 3-Role Coordinated (/runs/coordinated)\nEVIDENCE_READER -> PLANNER -> CRITIC"]
        LLM["EnterpriseLlmGateway (6 Modes)\nSSRF Check + PII Scrubbing"]
        ARB["P7 DeterministicArbiter\nOrder-Invariant · Critic Dissent Preserved"]
        LED["OrchestrationRunService (V3/V4)\nSHA-256 Step Checkpoints"]
        GND --> MODES --> LLM --> ARB
        MODES --> LED
    end

    subgraph MLB["3. Toggle-Gated Predictive ML (S08 control-core :8082 + MLT01 :8094)"]
        MGT["MlTrainingOrchestrationService\nDual Gate: Server Flag + Tenant Toggle"]
        LOAD["ml-trainer features.py\nParquet (s3/gs/file) or SQL (psycopg/sqlite)\n422 LIVE_DATASET_REQUIRED Guard"]
        RAY["Keras 3 (torch/jax/tf) +\nRay Data -> Tune -> Train -> Serve"]
        MC["MlPromotionService (V3/V5)\nBrier<=0.12 · Fairness<=0.05 · Drift<=0.15\nAuto-Demote >0.15 -> SHADOW"]
        QUANT["S13 QuantitativeShadowEngine\nSec 10.5 SHADOW_NON_AUTHORITATIVE"]
        MGT -->|"POST /v1/train"| LOAD --> RAY --> MC
    end

    DET["Deterministic Core Authority\nS05 CoreRuleEvaluator + S10 OPA + S11 Temporal"]

    ARB -.->|"Human Draft Only (Never Actuates)"| DET
    MC -.->|"SHADOW Scores Only (Policy-Gated)"| DET
    QUANT -.->|"Benchmark Math Only"| DET
    DET -->|"Governs Customer AI Agents"| AWL_REG

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef gateStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    class DET,AWL_REG coreStyle;
    class GND,MODES,LLM,ARB,LED,RAY,QUANT advisoryStyle;
    class MGT,LOAD,MC gateStyle;
```

- **Zero-Assumption Separation:** Even with coordinated agents (`S09`) or promoted `BOUNDED_AUTOMATION` models (`S08`), neither subsystem can bypass `S04` empirical evidence qualification (`422 SYNTHETIC_FALLBACK_FORBIDDEN`), `S05` deterministic rules (`GOV-TEL-001`), `S10` OPA Rego & two-person approval, or `S11` Temporal/P6 verification (`ADR-002`).

---

## 5. How UACRF Realizes Multi-Layer, Adaptive, Closed-Loop Governance

Every claim in UACRF's name—"multi-layer", "adaptive", and "closed-loop"—maps directly to concrete code paths, isolation boundaries, and intentional Human-in-the-Loop / shadow safety gates across `S01`–`S14`:

| Property | Concrete Architectural Implementation | Key Services & Guardrails | Default Boundary / Opt-In Gate |
|---|---|---|---|
| **Multi-Layer** | Evaluates vertical dependencies simultaneously across Infrastructure, Platform, Application, Data, Security, Governance, and AI layers plus Business Journeys (`/journeys`) and 9 shared-fate correlation domains (`REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, `VENDOR`). | `S03` Discovery + `PiiPhiScrubber`, `S06` Neo4j (`58` labels / `55` rels), `S05` `CoreRuleEvaluator`, `S07` `PathIndependenceCertifier`, `S09` Critic Gate, `S14` OSCAL `1.1.2` | Generic workload & customer AI agent promotion (`/services#promotion-inbox`), Prometheus/Datadog SLI + PagerDuty/Traversal webhook importers (`S03`), and native Terraform `tfplan.json` shift-left gate (`uacrf-ci-gate.sh` + `uacrf_tfplan_parser.py`) work today; enterprise AI-provider adapters (`Bedrock`/`Vertex`/`Azure`/`OCI`) remain opt-in/roadmap items on [Bucket 6](../traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md#7-consolidated-pending-work-register-plain-english-checklist). |
| **Closed-Loop** | Connects read-only discovery → `PiiPhiScrubber` → WORM qualification (`S04`, no synthetic fallback) → Neo4j single-writer projection + drift audit (`S06`) → 9-axis & deterministic assessment (`S07`/`S05`) → zero-assumption `OPA` & two-person approval (`S10`) → recovery verification (`S11`) → `Learn -> Adapt` (`S08`) & immutable `OSCAL` proof (`S14`). | `QualificationEngine` (`422 SYNTHETIC_FALLBACK_FORBIDDEN`), `GraphDriftReconciler`, `DecisionEnvelope` (`P1`), `CrossLayerValidator` (`P6`), Temporal `1.25` | Defaults to Human-in-the-Loop **`DRY_RUN_SIMULATED`** (`PROPOSED_AWAITING_HUMAN` -> `POST /v1/recovery/executions/{id}/confirm-manual` verified live against `S05`) unless separate `NFR-SEC-003` cloud write roles are enabled. |
| **Adaptive** | Clamps maximum automation by Critical Sector (`Levels 0–4`), invalidates stale approvals mid-incident if topology widens (`409 WIDENING`), converts lessons into two-person approved threshold/runbook/drill updates, and keeps optional ML models bounded via drift auto-demotion. | `S02` `SectorProfileService`, `S10` `MaterialGraphDeltaClassifier`, `S08` `AdaptationLifecycleService`, `MlPromotionService`, `ml-trainer` | `S08`/`S13` `QuantitativeShadowEngine` and optional `Keras 3 + Ray` models remain **`SHADOW_NON_AUTHORITATIVE`** (`ADR-002`) until live telemetry exports are wired; rules require dual human review. |

---

## 6. Core Non-Overridable Invariants

1. **No Dual-Write:** Services commit business state and outbox records atomically in PostgreSQL; `S06` projects into Neo4j idempotently and verifies drift continuously.

2. **Zero-Assumption by Default:** Missing, expired, provisional, drifted, or contradicted evidence yields `UNKNOWN`, `TAMPER_DETECTED`, or `DENY`.

3. **Separation of Duties:** No identity may propose and approve a high-risk action, approve its own knowledge/impact profile, or conduct independent review on its own assessment.

4. **Canonical Ontology & Data Minimization:** Every Neo4j node/edge must pass `Neo4jOntology` (`58` labels, `55` relationships) and prohibited-key checks (`secret`, `password`, `ssn`, `credit_card`, `raw_log_body`).

5. **Protected AI vs. Advisory Isolation:** Customer AI workloads require empirical quality/safety/fallback checks (`S04`); solution-specific advisors (`S09`) preserve blocking critic dissent and obey kill switches.

---

## 7. Architecture Decisions, Diagrams & Compliance Traceability

- **Implemented Solution Class Diagrams (`CD-01`–`CD-08`):** [CLASS_DIAGRAMS.md](../diagrams/CLASS_DIAGRAMS.md)
- **Sequence & Activity Diagrams:** [SEQUENCE_DIAGRAMS.md](../diagrams/SEQUENCE_DIAGRAMS.md) · [ACTIVITY_DIAGRAMS.md](../diagrams/ACTIVITY_DIAGRAMS.md)
- **Architecture Decision Records:** [ADR-001](../adr/ADR-001-polyglot-authority.md) (Polyglot Authority) · [ADR-002](../adr/ADR-002-advice-not-authority.md) (Advice != Authority) · [ADR-003](../adr/ADR-003-multicloud-spi-isolation.md) (Multi-Cloud SPI) · [ADR-004](../adr/ADR-004-zero-trust-edge-and-rls.md) (Zero-Trust Edge & RLS) · [ADR-005](../adr/ADR-005-common-controls-fips-assurance.md) (Common Controls & FIPS) · [ADR-006](../adr/ADR-006-modulith-core-and-trust-boundary-pods.md) (Modulith Core & Trust-Boundary Pods)
- **Specs & Traceability:** [TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md](TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md) · [ENTERPRISE_COMPLIANCE_AND_ROADMAP.md](../compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md) · [REQUIREMENTS_TRACEABILITY_MATRIX.md](../traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md)
