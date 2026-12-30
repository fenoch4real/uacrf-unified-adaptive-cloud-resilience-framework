# Milestone 3 Flows — Assess, Path Independence (P5) & Sealed Envelopes (P1)

## 1. Assessment Review, Separation of Duties & P1 Sealing Sequence

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Owner as Technical Reviewer
    actor Indep as Independent Reviewer
    participant UX as UX01 Report UI
    participant EDGE as EDGE01 Gateway
    participant S07 as S07 Assessment (control-core :8082)
    participant SGN as EnvelopeSigner (RS256)

    Owner->>UX: Run Target Customer Journey Assessment & Approve Technical Review
    UX->>EDGE: POST /v1/assessments (targetJourneyId + P5 GraphTopologyQuery) & reviews (TECHNICAL)
    EDGE->>S07: Forward with X-UACRF-Actor-Id (emits ASSESSMENT_UNIT via MeteringRecorder)
    Indep->>UX: Approve Independent Review
    UX->>EDGE: POST /v1/assessments/{id}/reviews (INDEPENDENT)
    alt actorId equals assessorId or serviceOwnerId
        S07-->>UX: 403 SELF_REVIEW_FORBIDDEN
    else Distinct reviewer approved both gates
        S07-->>S07: Mark report_status = ISSUED
        Indep->>UX: Seal RS256 DecisionEnvelope
        UX->>EDGE: POST /v1/assessments/{id}/envelopes
        S07->>SGN: Sign canonical SHA-256 manifest
        SGN-->>S07: RS256 JWS + payloadSha256
        S07-->>UX: DecisionEnvelopeDto
    end
```

## 2. Correlation-Domain Independence (P5) Activity Flow

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Start([Evaluate Primary vs Alternate Path]) --> Lookup["Enrich Path Maps via S06 GraphTopologyQuery (Neo4j + PG fan-in SPOFs)"]
    Lookup --> Extract["Compare Domains: REGION, ZONE, CLUSTER, IDP, KMS_KEY, DNS, DATA_STORE"]
    Extract --> Empty{"Either map empty?"}
    Empty -- Yes --> Unknown["Return UNKNOWN"]
    Empty -- No --> Intersect["Find shared domain values"]
    Intersect --> Disjoint{"Zero shared domains?"}
    Disjoint -- Yes --> Certified["CERTIFIED"]
    Disjoint -- No --> Critical{"Shared IDP / KMS / REGION / DNS / DATA_STORE?"}
    Critical -- Yes --> NotIndep["NOT_INDEPENDENT + Witness domains"]
    Critical -- No --> Cond["CONDITIONALLY_CERTIFIED"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class Certified,Cond coreStyle;
    class Unknown denyStyle;
    class Extract,Critical storageStyle;
```
