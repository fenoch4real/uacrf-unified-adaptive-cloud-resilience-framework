# UACRF Documentation Hub — Organized Table of Contents

> **Welcome to the UACRF Knowledge Center!** UACRF is an independent operational resilience and executable governance control plane (*Signals & AI Advise; Verified Policy Decides*, [`ADR-002`](adr/ADR-002-advice-not-authority.md)). Every document in this folder is organized below by **why you are here today**—whether you are learning the concepts for the first time, tracing Java & Python classes, checking architecture diagrams, deploying across `AWS`/`GCP`/`Azure`/`OCI`, mapping [how UACRF sits alongside 13 industry standards](compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md), or reviewing what work remains for production launch.

> [!TIP]
> **First time here?** Read in this order:
> 1. [Root Project Overview](../README.md) *(3 minutes — what UACRF solves and how to boot it)*
> 2. [Module 0: Absolute Beginner Primer (Zero Prerequisites)](training/00_START_HERE_ABSOLUTE_BEGINNERS_PRIMER.md) *(30 minutes — cloud basics, live 10-minute UI tour, full glossary)*
> 3. [Module 1: Foundations & Why UACRF Exists](training/01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md) *(35 minutes — everyday analogies for the core architecture)*
> 4. [Platform Reference & Pending Work Rollup](Platform-reference.md) *(5 minutes — ports, SKUs, and live status)*

---

## Visual Navigation Map

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    TOC["docs/README.md\nMaster Documentation Hub"] --> Learn["1. Training Curriculum\ndocs/training/"]
    TOC --> Code["2. Javadoc & Coding Concepts\ndocs/javadoc/"]
    TOC --> Arch["3. System Specs & ADRs\narchitecture/ + adr/"]
    TOC --> Diag["4. Diagrams & Flows\ndiagrams/ + flows/"]
    TOC --> Deploy["5. Infra & External Rollout\ndeployment/"]
    TOC --> Comp["6. Compliance & Traceability\ncompliance/ + traceability/"]

    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    class Deploy triggerStyle;
```

---

## 1. Hands-On Zero-to-Expert Training Curriculum (Novice to Principal Practitioner)

*Designed so an absolute novice can start from zero and progress all the way to expert production operations—complete with everyday analogies, UI click-throughs (`:8080` & `:8490`), quizzes + answer keys, and expert capstone scenarios.*

| Order | Document | Focus | Link |
|---|---|---|---|
| **Hub** | Syllabus, Tracks & Local Workbench | Novice/Operator/Engineer/Auditor/Expert paths + `--profile uacrf` ports | [training/README.md](training/README.md) |
| **0** | Start Here: Cloud, Microservices & Primer | Zero-prerequisite basics, HTTP codes, `SLI`/`SLO`/`RTO`/`RPO`, Live UI Tour & Glossary | [training/00_START_HERE_ABSOLUTE_BEGINNERS_PRIMER.md](training/00_START_HERE_ABSOLUTE_BEGINNERS_PRIMER.md) |
| **1** | Foundations & Why UACRF Exists | Advice != Authority, Zero-Assumption `UNKNOWN`, Polyglot Data, SKUs & RLS | [training/01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md](training/01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md) |
| **2** | Deep Dive: Identity, Discovery, Sectors & Graph | `S01`–`S06`, 6 Sector Profiles, PII scrubbing, WORM Evidence, Neo4j Drift | [training/02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md](training/02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md) |
| **3** | Deep Dive: Rules, Assessments, Policy & Recovery | `S05`, `S07` `P5`/`P1`, `S10` OPA/`P2`/`P3`/Break-Glass, `S11` Temporal & `P6` | [training/03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md](training/03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md) |
| **4** | Deep Dive: AI Safety, Adaptation, Assurance & Lab | `S09` `P7`, `Learn->Adapt` (`S08`), Keras 3 + Ray, `S14` OSCAL, Dual UI/CLI Lab | [training/04_DEEP_DIVE_AI_SAFETY_ASSURANCE_AND_UI.md](training/04_DEEP_DIVE_AI_SAFETY_ASSURANCE_AND_UI.md) |
| **5** | Expert Mastery: Helm, Rego, Multi-Cloud & Drills | `infra/helm/uacrf`, `baseline.rego`, PITR/k6 drills, Incident Matrix & Capstone | [training/05_EXPERT_PRODUCTION_ARCHITECTURE_OPERATIONS_AND_MASTERY.md](training/05_EXPERT_PRODUCTION_ARCHITECTURE_OPERATIONS_AND_MASTERY.md) |

---

## 2. Javadoc & Coding Concepts Reference

*Explains **why** every safety rule exists alongside exact Java `25` / Spring Boot `4.1.2` and Python `3.12` classes, REST paths, and Flyway schemas.*

| Part | Document | Modules Covered | Link |
|---|---|---|---|
| **Hub** | Javadoc Workspace Guide | `9`-module Maven workspace (`control-core` + `3` libs + `3` isolated services + unified `edge-gateway` [`EDGE01`+`UX01`]) + `ml-trainer`, `mvn javadoc:javadoc` | [javadoc/README.md](javadoc/README.md) |
| **Part 1** | Shared Libraries & Concepts | `uacrf-contracts`, `uacrf-crypto`, `uacrf-outbox` (`FORCE RLS` + Outbox) | [javadoc/01_SHARED_LIBRARIES_AND_CONCEPTS.md](javadoc/01_SHARED_LIBRARIES_AND_CONCEPTS.md) |
| **Part 2** | Core Control Plane (`S01`–`S07`) | Identity, Catalog, 4-Cloud Discovery, WORM Evidence, Neo4j Graph, Rules, Assessments | [javadoc/02_CORE_SERVICES_S01_TO_S07.md](javadoc/02_CORE_SERVICES_S01_TO_S07.md) |
| **Part 3** | Governance, Recovery, AI & Edge (`S08`–`UX01`) | Policy, Temporal Recovery, Knowledge/ML (`ml-trainer`), Advisory, Reporting, Edge, UI | [javadoc/03_GOVERNANCE_RECOVERY_AI_AND_EDGE_S08_TO_UX01.md](javadoc/03_GOVERNANCE_RECOVERY_AI_AND_EDGE_S08_TO_UX01.md) |

---

## 3. System Architecture, Domain Specs & Decision Records (`ADRs`)

### High-Level Architecture & Compliance Model
| Document | What You Will Find Inside | Link |
|---|---|---|
| **Platform Reference** | Master module/port directory, 7 SKUs, 4 editions, requirements rollup & pending work | [Platform-reference.md](Platform-reference.md) |
| **10 Problems & Benchmarks** | Verified industry stats (`Uptime`, `New Relic`, `IBM`, `Flexera`, `DBIR`, `DORA`) mapped 1:1 to live UACRF code & boundaries | [PROBLEMS_SOLVED_AND_BENCHMARKS.md](PROBLEMS_SOLVED_AND_BENCHMARKS.md) |
| **System Overview** | Full polyglot topology (`Postgres`, `Neo4j`, `Kafka`, `WORM`, `OPA`, `Temporal`, `ml-trainer`) | [architecture/SYSTEM_OVERVIEW.md](architecture/SYSTEM_OVERVIEW.md) |
| **Chaos & Case-Study Sandbox Spec** | Chaos Toolkit + Toxiproxy design + **5 multi-cloud profiles (`Northstar`, `AWS`, `GCP`, `Azure`, `OCI`)** & Terraform labs | [architecture/CHAOS_SIMULATION_SANDBOX_SPEC.md](architecture/CHAOS_SIMULATION_SANDBOX_SPEC.md) |
| **Technical Approach & CCF** | 9 capability pillars and 3-wave Common Control Framework | [architecture/TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md](architecture/TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md) |

### Service-by-Service Specifications (`architecture/`)
| Service Scope | Link |
|---|---|
| `S01` Identity & Delegation | [S01_IDENTITY_SPEC.md](architecture/S01_IDENTITY_SPEC.md) |
| `S02` Catalog, Customer Journeys & AI Workloads | [S02_CATALOG_JOURNEY_SPEC.md](architecture/S02_CATALOG_JOURNEY_SPEC.md) |
| `S03`, `S04`, `S06` Discovery, WORM Evidence & Neo4j Graph | [S03_S04_S06_INGESTION_EVIDENCE_GRAPH_SPEC.md](architecture/S03_S04_S06_INGESTION_EVIDENCE_GRAPH_SPEC.md) |
| `S05`, `S10` Objectives, Core Rules, OPA & Authority | [S05_S10_CONTROL_OPA_AUTHORITY_SPEC.md](architecture/S05_S10_CONTROL_OPA_AUTHORITY_SPEC.md) |
| `S07` Journey Assessments, `P5` Path Independence & `P1` Sealing | [S07_ASSESSMENT_P1_P5_SPEC.md](architecture/S07_ASSESSMENT_P1_P5_SPEC.md) |
| `S08`, `S09`, `S12`, `S13` + `ml-trainer` Knowledge, AI Advisors & ML | [S08_S09_S12_S13_KNOWLEDGE_ADVISORY_QUANT_SPEC.md](architecture/S08_S09_S12_S13_KNOWLEDGE_ADVISORY_QUANT_SPEC.md) |
| `S11` Temporal Recovery Orchestration (`P3` / `P6`) | [S11_RECOVERY_P3_P6_SPEC.md](architecture/S11_RECOVERY_P3_P6_SPEC.md) |
| `S14` Commercial Metering, Crosswalk, Webhooks, OSCAL & Assurance Rooms | [S14_REPORTING_ASSURANCE_SPEC.md](architecture/S14_REPORTING_ASSURANCE_SPEC.md) |

### Architecture Decision Records (`adr/`)
| ID | Core Architectural Choice | Link |
|---|---|---|
| **ADR-001** | Polyglot Authority Split (`PostgreSQL 17` + `Neo4j 5.26` + `WORM` + `Temporal`) | [adr/ADR-001-polyglot-authority.md](adr/ADR-001-polyglot-authority.md) |
| **ADR-002** | Advice Is Never Authority & No-Synthetic-Fallback | [adr/ADR-002-advice-not-authority.md](adr/ADR-002-advice-not-authority.md) |
| **ADR-003** | Multi-Cloud `SPI` Isolation (`AWS`, `GCP`, `Azure`, `OCI`, `Kubernetes`) | [adr/ADR-003-multicloud-spi-isolation.md](adr/ADR-003-multicloud-spi-isolation.md) |
| **ADR-004** | Zero-Trust Edge Gateway & Database-Level Row-Level Security (`FORCE RLS`) | [adr/ADR-004-zero-trust-edge-and-rls.md](adr/ADR-004-zero-trust-edge-and-rls.md) |
| **ADR-005** | Common Control Framework, FIPS `140-3` Keys & Watermarked Assurance | [adr/ADR-005-common-controls-fips-assurance.md](adr/ADR-005-common-controls-fips-assurance.md) |
| **ADR-006** | Spring Modulith Core, Trust-Boundary Pods & Enterprise Engine Rationale | [adr/ADR-006-modulith-core-and-trust-boundary-pods.md](adr/ADR-006-modulith-core-and-trust-boundary-pods.md) |

---

## 4. Diagrams & Milestone Flow Guides

### Enterprise Mermaid Suites (`diagrams/`)
| Diagram Suite | Contents | Link |
|---|---|---|
| **Class Diagrams (`CD-01`–`CD-08`)** | Shared contracts/crypto, `S01`–`S14` services, practical Sector Profiles & Adaptation (`CD-08`), Edge/UI (`OperatingLandscapeMap`), and `ml-trainer` Python sidecar | [diagrams/CLASS_DIAGRAMS.md](diagrams/CLASS_DIAGRAMS.md) |
| **Sequence Diagrams (`SD-01`–`SD-17`)** | Time-ordered API/event interactions including 4-cloud polling, `P1`–`P7`, `S14` webhooks/OSCAL, Ray/Keras ML, `Learn->Adapt` (`SD-16`), and Journey Rollup + live Overview grounding (`SD-17`) | [diagrams/SEQUENCE_DIAGRAMS.md](diagrams/SEQUENCE_DIAGRAMS.md) |
| **Activity Diagrams (`AD-01`–`AD-16`)** | Decision trees, zero-assumption `UNKNOWN` branches, Golden LLM CI & 42-spec Playwright E2E gate (`AD-11`), drift freeze, auto-rollback, ML gates, and Sector/Journey Overview (`AD-15`–`AD-16`) | [diagrams/ACTIVITY_DIAGRAMS.md](diagrams/ACTIVITY_DIAGRAMS.md) |

### Milestone Walkthrough Flows (`flows/`)
| Milestone Flow | Domain | Link |
|---|---|---|
| **M1 Flows** | Identity Two-Person Grants & Delegation Exchange | [flows/M1_IDENTITY_AND_JOURNEY_FLOWS.md](flows/M1_IDENTITY_AND_JOURNEY_FLOWS.md) |
| **M2 Flows** | Ingestion, Evidence Qualification & Graph Projection | [flows/M2_EVIDENCE_AND_GRAPH_FLOWS.md](flows/M2_EVIDENCE_AND_GRAPH_FLOWS.md) |
| **M3 Flows** | Path Independence (`P5`) & Sealed Envelopes (`P1`) | [flows/M3_ASSESS_AND_ENVELOPE_FLOWS.md](flows/M3_ASSESS_AND_ENVELOPE_FLOWS.md) |
| **M4 Flows** | Continuous Control, OPA Policy & Bounded Authorization | [flows/M4_CONTROL_AND_AUTHORITY_FLOWS.md](flows/M4_CONTROL_AND_AUTHORITY_FLOWS.md) |
| **M5 Flows** | Recovery Execution, 8-Layer Validation & Rollback (`P6`) | [flows/M5_RECOVERY_AND_VALIDATION_FLOWS.md](flows/M5_RECOVERY_AND_VALIDATION_FLOWS.md) |
| **M6–M8 Flows** | Advisory Dissent (`P7`) & Toggle-Gated Keras 3 + Ray ML | [flows/M6_M8_KNOWLEDGE_AGENTS_QUANT_FLOWS.md](flows/M6_M8_KNOWLEDGE_AGENTS_QUANT_FLOWS.md) |

---

## 5. Deployment, Rollout & Pending Work Tracker

| Document | Focus & Actionability | Link |
|---|---|---|
| **Local & Multi-Cloud Setup** | Step-by-step `AWS`, `GCP`, `Azure`, `OCI` (incl. Ampere A1 VM hosting + manual `.github/workflows/deploy-oci.yml`) & `OTel` setup | [deployment/LOCAL_AND_TARGET_INFRA.md](deployment/LOCAL_AND_TARGET_INFRA.md) |
| **Complex 4-Cloud Terraform Lab** | Provision multi-region `AWS`/`GCP`/`Azure`/`OCI` workloads + intentional `P5` SPOF traps in your own accounts (`run-lab.sh`) | [infra/terraform/complex-multicloud-lab/README.md](../infra/terraform/complex-multicloud-lab/README.md) |
| **External Rollout & Certification Approach** | Ordered runbook (`Terraform -> Credentials -> k6 & PITR -> Live Recovery -> Phase E4`) covering **all pending external work** | [deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md](deployment/EXTERNAL_ROLLOUT_AND_CERTIFICATION_APPROACH.md) |
| **Enterprise Compliance Roadmap (`E1`–`E4`)** | Completed security/SSDF hardening (`E1`–`E3`) + remaining organizational certification steps (`E4`) | [compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md](compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md) |
| **Operational Ownership Charter** | Production GA accountability slots (`NFR-OPS-002`) & P0/P1 escalation SLAs | [compliance/OPERATIONAL_OWNERSHIP_CHARTER.md](compliance/OPERATIONAL_OWNERSHIP_CHARTER.md) |
| **Requirements Traceability Matrix** | Row-by-row status across all `103` FRs, `28` NFRs, `7` SKUs, `14` chaos scenarios, `13` regulations + **Section 7 Pending Work Register** | [traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md](traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md) |
| **Epics, User Stories & GitHub Sync** | Reverse-engineered `10` Epics & `47` User Stories (`36` Done vs `11` Pending) synced idempotently to GitHub Milestones, Issues & Projects v2 via [`infra/scripts/sync-github-project.py`](../infra/scripts/sync-github-project.py) | [traceability/EPICS_AND_USER_STORIES.md](traceability/EPICS_AND_USER_STORIES.md) |
