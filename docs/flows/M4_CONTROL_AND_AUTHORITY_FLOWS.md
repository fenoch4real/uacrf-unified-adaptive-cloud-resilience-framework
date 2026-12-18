# Milestone 4 Flows — Continuous Control, OPA Policy, P2 Graph Delta & P3 Authorization

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Proposer as SRE Proposer (Luis)
    actor Owner as Service Owner (Maya)
    participant S05 as S05 Objectives & Rules
    participant S04 as S04 Qualified Evidence
    participant S10 as S10 OPA & Authority
    participant P2 as P2 MaterialGraphDeltaClassifier
    participant S11 as S11 Downstream Recovery

    S05->>S04: Verify fresh qualified evidence (Production boundary GOV-TEL-001 -> UNKNOWN if stale)
    S05->>S05: Evaluate SLI/Rules -> RiskState = ELEVATED (rolled up to /control Customer Journey Exposure)
    Proposer->>S10: Create RecoveryProposal (scope=1 deployment, reversible)
    S10->>S10: Evaluate OPA Rego -> APPROVAL_REQUIRED
    Owner->>S10: Approve Proposal (approverId != proposerId)
    Owner->>S10: Request BoundedRecoveryAuthorization
    S10->>P2: Classify live Neo4j revision delta
    alt WIDENING / TARGET_CHANGING / FALLBACK_CHANGING / INDETERMINATE
        P2-->>S10: Invalidate authorization (409 MATERIAL_GRAPH_DELTA_INVALIDATED)
    else IMMATERIAL or NARROWING
        S10->>S10: Sign RS256 JWS BoundedRecoveryAuthorization + store unique nonce
        S10-->>S11: Single-use token (verified & nonce-consumed on dispatch)
    end
```
