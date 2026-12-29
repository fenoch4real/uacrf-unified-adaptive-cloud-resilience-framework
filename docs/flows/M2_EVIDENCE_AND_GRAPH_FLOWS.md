# Milestone 2 Architecture, Sequence, Activity & Deployment Diagrams

## 1. Ingestion, Qualification & Graph Projection Architecture

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    Clouds["GCP / AWS / Azure / OCI / OTel / SAMPLE_LOCAL"] --> S03["S03 Discovery & Verify IAM (:8084)"]
    S03 -->|"Normalized Observations + Edges"| S04["S04 Evidence Qualification (:8082)"]
    S03 -->|"Ontology-Checked Topology + Candidates"| S06["S06 Sole Neo4j Writer (:8082)"]
    S03 -.-> PG_DI[("PostgreSQL uacrf_discovery")]
    S04 -->|"WORM Object Blobs + Verdicts"| PG_EV[("PostgreSQL uacrf_core.evidence / S3 Lock")]
    S06 -->|"58-Label / 55-Rel Cypher MERGE"| NEO4J[("Neo4j 5.26")]
    S06 -->|"Revision Digests"| PG_GR[("PostgreSQL uacrf_core.graph")]
    UX01["UX01 React 19 + React Flow (:8081)"] --> EDGE01["EDGE01 Gateway (:8080)"]
    EDGE01 --> S03
    EDGE01 --> S04
    EDGE01 --> S06

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef triggerStyle fill:#fffbeb,stroke:#d97706,color:#78350f,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class S04,EDGE01 coreStyle;
    class S03,UX01 advisoryStyle;
    class Clouds triggerStyle;
    class S06,PG_EV,NEO4J,PG_GR storageStyle;
```

## 2. Evidence Qualification & No-Synthetic-Fallback Sequence Diagram

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Owner as Service Owner
    participant UX as UX01 Evidence Hub
    participant EDGE as EDGE01 Gateway
    participant S04 as S04 Evidence (control-core :8082)
    participant QE as QualificationEngine
    participant WORM as Object Lock Blob Store

    Owner->>UX: Submit evidence item (sourceKind, detail, graphRevision)
    UX->>EDGE: POST /v1/evidence/packages/{id}/items
    EDGE->>S04: Forward with X-UACRF-Actor-Id
    S04->>QE: qualify(itemKey, sourceKind, expectedRevision, ttl)
    alt sourceKind is KNOWLEDGE_DOC or ADVISORY_DRAFT
        QE-->>S04: Throw SYNTHETIC_FALLBACK_FORBIDDEN (422)
        S04-->>UX: Flash error (Missing probes stay UNKNOWN)
    else Empirical evidence matches active graphRevision & TTL > 0
        QE-->>S04: QualificationVerdict(QUALIFIED, CURRENT, sha256)
        S04->>WORM: Store immutable payload (worm_locked=true)
        S04->>S04: Recompute package completeness & emit outbox event
        S04-->>UX: Updated EvidencePackageDto
    end
```

## 3. Dependency & AI Lineage Inspection Activity Diagram

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Start([Open Dependencies or AI Dependencies View]) --> Query["S06 Bounded Traversal (depth 1..3)"]
    Query --> CheckUncertain{"Show uncertain links?"}
    CheckUncertain -- Yes --> IncludeDashed["Render CONFIRMED solid + UNCERTAIN dashed"]
    CheckUncertain -- No --> FilterConfirmed["Render CONFIRMED edges only"]
    IncludeDashed --> DisplayNotice["Display Non-Causation Notice & React Flow Graph"]
    FilterConfirmed --> DisplayNotice
    DisplayNotice --> TapEdge["Operator selects edge in graph"]
    TapEdge --> Inspect["Inspect Importance, Source, Owner Confirmation"]
    Inspect --> ConfirmOwner{"Owner confirms dependency?"}
    ConfirmOwner -- Yes --> PostConfirm["POST /v1/graph/edges/{id}/confirm -> CONFIRMED"]
    ConfirmOwner -- No --> KeepVisible["Keep edge flagged for review"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    class Query,FilterConfirmed,TapEdge,PostConfirm,KeepVisible coreStyle;
```

## 4. Local & Target Deployment View (Milestone 2 Addition)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TB
    subgraph DockerHost["Docker Compose / Kubernetes Namespace"]
        UX01["UX01 (:8081)"] --> EDGE01["EDGE01 (:8080)"]
        EDGE01 --> S03["S03 Discovery (:8084)"]
        EDGE01 --> S04["S04 Evidence (:8082)"]
        EDGE01 --> S06["S06 Graph (:8082)"]
        S03 --> PG[("PostgreSQL 17 (:5432)")]
        S04 --> PG
        S06 --> PG
        S06 --> NEO[("Neo4j 5.26 (:7687)")]
        S04 --> MINIO[("LocalStack S3 Object Lock (:9010 host / :4566 container)")]
    end

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class EDGE01,S03,S04,S06 coreStyle;
    class UX01 advisoryStyle;
    class PG,NEO,MINIO storageStyle;
```
