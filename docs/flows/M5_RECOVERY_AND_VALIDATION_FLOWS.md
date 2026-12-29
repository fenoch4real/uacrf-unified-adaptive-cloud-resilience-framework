# Milestone 5 Flows — Recovery Orchestration (P3) & Cross-Layer Validation (P6)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart TD
    Start([Execute Signed BoundedRecoveryAuthorization]) --> KS{"Kill Switch Active?"}
    KS -- Yes --> Block["409 KILL_SWITCH_ACTIVE"]
    KS -- No --> Checks{"Valid Expiry, Tenant, Audience & Target?"}
    Checks -- No --> Deny["403 TARGET_SUBSTITUTION / AUDIENCE_MISMATCH"]
    Checks -- Yes --> Nonce{"Consume Single-Use Nonce?"}
    Nonce -- Already Used --> Replay["409 NONCE_REPLAY_DETECTED"]
    Nonce -- Fresh --> Adapter["ProviderActionAdapter.execute(targetVersion)"]
    Adapter --> DAG["P6 8-Layer Validation DAG (S03 Conns + S06 Graph + S05 Eval + S04 Evidence + S10 Policy + S09 Advisory + Optional Synthetic Probe URL)"]
    DAG --> Mandatory{"All Mandatory Layers Passed?"}
    Mandatory -- Yes --> Succeeded["SUCCEEDED + Outbox Event"]
    Mandatory -- No --> Comp["adapter.compensate(previousVersion / compPlanId) -> COMPENSATED"]
    DryRun["Default DRY_RUN_SIMULATED: PROPOSED_AWAITING_HUMAN"] -. "/recover confirm-manual + S05 Health" .-> Confirmed["HUMAN_CONFIRMED_VERIFIED / HUMAN_ROLLED_BACK"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef denyStyle fill:#fef2f2,stroke:#dc2626,color:#991b1b,stroke-width:1.5px;
    class Checks,DAG,Succeeded,Confirmed coreStyle;
    class Adapter,DryRun advisoryStyle;
    class Block,Deny,Replay,Comp denyStyle;
```
