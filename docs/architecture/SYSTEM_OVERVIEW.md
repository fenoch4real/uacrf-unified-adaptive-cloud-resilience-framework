# UACRF System Architecture Overview (Multi-Cloud & Enterprise Compliance)

> **In Plain English:** Think of UACRF like an airport air-traffic control tower. Every microservice has one clear job—watching incoming weather (`S03`), checking whether instruments are trustworthy (`S04`), maintaining the live runway map (`S06`), watching safety limits (`S05`/`S07`), requiring two-person clearance before moving traffic (`S10`), verifying the runway is actually clear after a move (`S11`), and locking every black-box recording (`S14`). Optional AI advisors (`S09`) and ML forecasters (`ml-trainer`) only suggest improvements; they can **never** grab the controls directly.

## 1. Enterprise Logical Microservice & Polyglot Authority Architecture

![UACRF Polyglot Control Plane Blueprint](../assets/uacrf-control-plane-blueprint.svg)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    Portal["UX01: Thymeleaf + Bootstrap 5.3 + Cytoscape.js (:8081)"] --> EDGE["EDGE01: API Gateway + OIDC/JWT (:8080)"]
    Auditor["External Auditor / Regulator"] -->|Watermarked Assurance Link| S14["S14: Commercial Metering & Assurance Rooms"]

    EDGE --> S01["S01: Identity & Delegation (:8082)"]
    EDGE --> S02["S02: Catalog & Customer Journeys (:8083)"]
    EDGE --> S03["S03: Multi-Cloud Connectors & PII Scrubber (:8084)"]
    EDGE --> S04["S04: Evidence Qualification & WORM Store (:8085)"]
    EDGE --> S05["S05: Objectives & Appendix I Rules (:8088)"]
    EDGE --> S06["S06: Topology & Graph Service (:8086)"]
    EDGE --> S07["S07: Assessment & P5/P1 Engine (:8087)"]
    EDGE --> S08["S08/S12/S13: Knowledge, Learning, Experiments & Quant (:8091)"]
    EDGE --> S09["S09: Solution-Specific Agent Advisors P7 (:8092)"]
    EDGE --> S10["S10: OPA Policy & P2/P3 Authority (:8089)"]
    EDGE --> S11["S11: Recovery Orchestrator P3/P6 (:8090)"]
    EDGE --> S14

    S08 -.->|"Toggle-Gated Sidecar (Off by Default)"| MLT["MLT01: ml-trainer (:8094)\nKeras 3 + Ray (Data / Tune / Train / Serve)"]

    S01 & S02 & S03 & S04 & S05 & S07 & S08 & S09 & S10 & S11 & S14 --> PG[("PostgreSQL 17 (Schema-per-Service + RLS + Outbox)")]
    PG -->|Leased Outbox Relay| BUS[("Kafka / Redpanda Event Spine")]
    BUS --> S04 & S06 & S05 & S12

    S06 --> PG
    S06 -- "Sole Writer (58 Labels / 55 Rels + Drift Check)" --> NEO[("Neo4j 5.26 Cluster")]
    S04 & S08 & S14 --> OBJ[("S3 / GCS / Azure Blob / OCI Object Lock WORM")]
    S01 & EDGE <--> IDP["Keycloak OIDC / MFA Federation"]
    S01 & S07 & S10 & EDGE --> KMS["Vault / Cloud HSM (FIPS 140-3 Crypto Profile)"]
    S10 --> OPA["Open Policy Agent Cluster"]
    S11 --> TEMP["Temporal Durable Workflow Cluster"]
    S09 -.->|Bounded Citation-Locked API| LLM["Enterprise Private LLM Endpoint (Bedrock / Vertex / Azure / OCI GenAI)"]

    S03 -->|Read-Only Discovery SPI| MultiCloud["GCP + AWS + Azure + OCI + OpenTelemetry"]
    S11 -.->|Single-Use P3 Bounded Action SPI| MultiCloud

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class EDGE,S01,S02,S03,S05,S06,S07,S10,S11,IDP,TEMP coreStyle;
    class Portal,S14,S08,S09,MLT,LLM advisoryStyle;
    class Auditor triggerStyle;
    class S04,PG,BUS,NEO,OBJ,KMS storageStyle;
```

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
    S03 --> S04["S04 Evidence Engine (:8085)"]
    S04 -->|"WORM Archive"| GCP_SEC & AWS_SEC & AZ_SEC & OCI_SEC
    S03 --> S06["S06 Neo4j Topology & P5 Domains (:8086)"]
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

## 4. Ecosystem Boundary: Public Website (`uacrf-website`), 5 Sector Profiles & Closed-Loop Adapt (`S02`/`S08`)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    Visitor["Prospective Buyer / Security Reviewer"] --> WEB["uacrf-website (Next.js Light Theme :3000)\nInteractive Operating Landscape · Diagnostic · 13 Crosswalks"]
    WEB -->|"Intake Form"| SQLite[("SQLite Ticket & Message Thread DB\n/request · /track · /ops")]
    SQLite -.->|"Optional Promotion Webhook"| S14_Promo["S14 Engagement Lifecycle (:8093)"]

    Admin["Authenticated Tenant Admin"] -->|"OIDC Bearer JWT"| EDGE2["EDGE01 API Gateway (:8080)\n+ UX01 Product Portal (:8081)"]
    EDGE2 -->|"PUT /v1/sectors/profile"| S02_Sec["S02 SectorProfileService (:8083)\nFinance · Healthcare · Gov · Telecom · Energy"]
    EDGE2 -->|"POST /v1/adaptations/*"| S08_Adapt["S08 AdaptationLifecycleService (:8091)\nDual-Approved Thresholds · Runbooks · Drills"]
    S02_Sec -->|"Autonomy Ceilings (0-4) & Dual Approval"| Rules["S05/S10 Deterministic Control & OPA Gate"]

    classDef webStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef storeStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class WEB,S08_Adapt webStyle;
    class EDGE2,S02_Sec,Rules,S14_Promo coreStyle;
    class SQLite storeStyle;
```

## 5. Core Non-Overridable Invariants
1. **No Dual-Write**: Services commit business state and outbox records atomically in PostgreSQL; `S06` projects into Neo4j idempotently and verifies drift continuously.
2. **Fail-Closed by Default**: Missing, expired, provisional, drifted, or contradicted evidence yields `UNKNOWN`, `TAMPER_DETECTED`, or `DENY`.
3. **Separation of Duties**: No identity may propose and approve a high-risk action, approve own knowledge/impact profile, or conduct independent review on own assessment.
4. **Canonical Ontology & Data Minimization**: Every Neo4j node/edge must pass `Neo4jOntology` (`58` labels, `55` relationships) and prohibited-key checks (`secret`, `password`, `ssn`, `credit_card`, `raw_log_body`).
5. **Protected AI vs. Advisory Isolation**: Customer AI workloads require empirical quality/safety/fallback checks (`S04`); solution-specific advisors (`S09`) preserve blocking critic dissent and obey kill switches.

## 6. Architecture Decisions, Diagrams & Compliance Traceability
- **Implemented Solution Class Diagrams (`CD-01`–`CD-06`):** [CLASS_DIAGRAMS.md](../diagrams/CLASS_DIAGRAMS.md)
- **Sequence & Activity Diagrams:** [SEQUENCE_DIAGRAMS.md](../diagrams/SEQUENCE_DIAGRAMS.md) | [ACTIVITY_DIAGRAMS.md](../diagrams/ACTIVITY_DIAGRAMS.md)
- **Architecture Decision Records:** [ADR-001](../adr/ADR-001-polyglot-authority.md) (Polyglot Authority), [ADR-002](../adr/ADR-002-advice-not-authority.md) (Advice != Authority), [ADR-003](../adr/ADR-003-multicloud-spi-isolation.md) (Multi-Cloud SPI), [ADR-004](../adr/ADR-004-zero-trust-edge-and-rls.md) (Zero-Trust Edge & RLS), [ADR-005](../adr/ADR-005-common-controls-fips-assurance.md) (Common Controls & FIPS)
- **Specs & Traceability:** [TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md](TECHNICAL_APPROACH_AND_COMPLIANCE_SPEC.md) | [ENTERPRISE_COMPLIANCE_AND_ROADMAP.md](../compliance/ENTERPRISE_COMPLIANCE_AND_ROADMAP.md) | [REQUIREMENTS_TRACEABILITY_MATRIX.md](../traceability/REQUIREMENTS_TRACEABILITY_MATRIX.md)
