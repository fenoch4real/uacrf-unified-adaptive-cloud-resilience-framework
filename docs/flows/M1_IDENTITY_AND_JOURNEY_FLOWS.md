# Milestone 1 Activity & Sequence Diagrams

## 1. Two-Person Grant Approval & Delegation Exchange (Activity)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    A[Admin admits HUMAN/SYSTEM principal] --> B[Principal stored with zero memberships]
    B --> C[Independent Approver submits grant decision]
    C --> D{Approver == Target or non-HUMAN?}
    D -->|Yes| E[Reject 403 SELF_APPROVAL_PROHIBITED / INELIGIBLE]
    D -->|No| F[Persist single-use GrantDecision with expiry]
    F --> G[Distinct Manager submits Membership creation]
    G --> H{Manager == Approver or Recipient, or Decision expired/consumed?}
    H -->|Yes| I[Reject 403/409 without granting membership]
    H -->|No| J[Atomically consume GrantDecision + insert Membership + Audit + Outbox]
```

## 2. Two-Person Grant Approval & Delegation Exchange (Sequence)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Admin as Bootstrap Admin
    actor Approver as Independent Approver
    participant UX as UX01 / EDGE01
    participant S01 as S01 Identity (control-core :8082)
    participant PG as PostgreSQL (uacrf_core.foundation)

    Admin->>UX: Admit principal (HUMAN)
    UX->>S01: POST /v1/principals (Idempotency-Key)
    S01->>PG: Insert principal + audit + outbox
    S01-->>UX: 201 Created (runtimeEffect=NONE)

    Approver->>UX: Approve owner.eligible for Maya
    UX->>S01: POST /v1/grants/decisions
    S01->>PG: Verify approver != target, insert grant_decision
    S01-->>UX: 201 Created (grantDecisionId)

    Admin->>UX: Apply approved membership
    UX->>S01: POST /v1/memberships (Idempotency-Key)
    S01->>PG: Lock decision, verify manager != approver/target, consume + insert membership
    S01-->>UX: 201 Created
```

## 3. Customer Journey & Impact Profile Review Lifecycle (Sequence)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Owner as Journey Owner
    actor Reviewer as Distinct Reviewer
    participant UX as UX01 / EDGE01
    participant S02 as S02 Catalog (control-core :8082)
    participant PG as PostgreSQL (uacrf_core.catalog)

    Owner->>UX: Open /journeys/:id (Add/Reorder Steps + Link SERVICE/AGENT Capabilities + Impact Draft)
    UX->>S02: POST /v1/customer-journeys, /steps, /steps:reorder, /capabilities & PUT /impact-profile
    S02->>PG: Persist journey, steps, capability bindings, SHA-256 contentDigest draft + outbox
    S02-->>UX: DRAFT revision 1

    Owner->>UX: Submit Impact Profile
    UX->>S02: POST /v1/customer-journeys/{id}/impact-profiles/1:submit
    S02->>PG: Transition DRAFT -> SUBMITTED + outbox

    Reviewer->>UX: Review Impact Profile
    UX->>S02: POST /v1/customer-journeys/{id}/impact-profiles/1:review
    alt reviewerId == authorId
        S02-->>UX: 403 SELF_REVIEW_PROHIBITED
    else distinct reviewer
        S02->>PG: Transition SUBMITTED -> APPROVED + audit + outbox
        S02-->>UX: 200 OK (APPROVED)
    end
    UX->>S02: GET /v1/customer-journeys/rollups (+ S05 RiskState -> computeJourneyHealthRows)
    S02-->>UX: Worst-state & blast-radius Business Exposure Rollup on /, /control, & /assess
```
