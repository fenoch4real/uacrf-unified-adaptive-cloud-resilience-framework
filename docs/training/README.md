# UACRF Hands-On Training Curriculum

> **Welcome!** This training guide takes you from zero to confident UACRF practitioner using **simple, everyday language**—while never hiding the exact Java classes, SQL tables, endpoints, and safety math underneath.

---

## 1. How to Read This Training Guide

Whether you operate production clouds, write Java backend services, or audit compliance controls, you can follow this four-part path in order:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    M1["Module 1: Foundations\nWhy UACRF Exists & Big Ideas"] --> M2["Module 2: Eyes & Map\nIdentity, Discovery, WORM & Graph"]
    M2 --> M3["Module 3: Brain & Hands\nRules, Assessments, Policy & Recovery"]
    M3 --> M4["Module 4: AI, Audits & UI\nAI Arbitration, Shadow Math, OSCAL & Lab"]

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    classDef storageStyle fill:#f8fafc,stroke:#475569,color:#0f172a,stroke-width:1.5px;
    class M3 coreStyle;
    class M4 advisoryStyle;
    class M2 storageStyle;
```

| Module | Link | Time to Read | Best For |
|---|---|---|---|
| **Module 1** | [Foundations & Why UACRF Exists](01_FOUNDATIONS_AND_WHY_UACRF_EXISTS.md) | 20 min | Everyone (`Operators`, `Developers`, `Auditors`) |
| **Module 2** | [Deep Dive: Identity, Discovery, Evidence & Graph](02_DEEP_DIVE_INGESTION_EVIDENCE_AND_GRAPH.md) | 30 min | Cloud Engineers, Data/Graph Engineers, Security |
| **Module 3** | [Deep Dive: Rules, Assessments, Policy & Recovery](03_DEEP_DIVE_CONTROL_POLICY_AND_DURABLE_RECOVERY.md) | 35 min | SREs, Platform Engineers, Policy Architects |
| **Module 4** | [Deep Dive: AI Safety, Shadow Math, Assurance, UI & Lab](04_DEEP_DIVE_AI_SAFETY_ASSURANCE_AND_UI.md) | 35 min | AI/ML Engineers, Compliance Auditors, Full-Stack Devs |

> [!TIP]
> **Looking for pure class/method API signatures?** Jump straight to the [Javadoc & Coding Reference](../javadoc/README.md). Keep both open side by side!

---

## 2. Quick Role Tracks

- **Site Reliability / Cloud Operator (`Assess`, `Control`, `Recover`):** Read **Module 1 -> Module 3 -> Module 4 (UI & Lab)** to understand fail-closed risk states, two-person approvals, break-glass limits, kill switches, and automatic 8-layer rollback.
- **Backend / Platform Engineer:** Read **all four modules in order**, keeping [`pom.xml`](../../pom.xml) and [Javadoc Reference](../javadoc/README.md) handy so you can trace every REST call through Spring Boot `4.1.2` controllers down to Flyway SQL tables.
- **Security / Compliance Auditor (`Evidence`):** Focus on **Module 1 -> Module 2 (Evidence & WORM) -> Module 3 (Policy & Sealed Receipts) -> Module 4 (OSCAL & Assurance Rooms)** to see how UACRF proves every decision without trusting a single engineer's word.

---

## 3. Your Local Practice Workbench (`docker-compose.yml`)

Before running tests or starting services locally, look at what UACRF starts for you in [`docker-compose.yml`](../../docker-compose.yml):

| Container | Technology | Port(s) | What Role It Plays Locally |
|---|---|---|---|
| `uacrf-postgres` | PostgreSQL `17-alpine` | `5432` | Authoritative relational store with Row-Level Security (`init-databases.sql`) |
| `uacrf-neo4j` | Neo4j `5.26-community` (+ APOC) | `7474`, `7687` | Dependency graph populated via [`01_constraints_and_indexes.cypher`](../../contracts/neo4j/01_constraints_and_indexes.cypher) |
| `uacrf-redpanda` | Redpanda `v24.3.1` | `9092`, `19092` | Kafka-compatible event bus fed by the Transactional Outbox relay |
| `uacrf-s3-worm` | LocalStack `3.8` (`s3`) | `9000` | Simulated S3 **Object Lock (WORM)** bucket `uacrf-evidence` |
| `uacrf-keycloak` | Keycloak `26.0` | `8180` | OAuth2/OIDC issuer loaded from [`uacrf-realm.json`](../../infra/keycloak/uacrf-realm.json) |
| `uacrf-opa` | Open Policy Agent `1.0.0` | `8181` | Deterministic Rego policy engine reading [`policies/`](../../policies) |
| `uacrf-temporal` | Temporal `1.25` | `7233` | Crash-proof workflow coordinator driving `recovery-service` sagas |
| `uacrf-otel-collector` | OpenTelemetry Collector `0.114.0` | `4317`, `4318` | Telemetry receiver wired via [`otel-collector-config.yaml`](../../infra/otel/otel-collector-config.yaml) |
| `uacrf-edge-gateway` *(`--profile uacrf`)* | Spring Boot `EDGE01` API Gateway | `8080` | Public API gateway routing across backend control-plane services |
| `uacrf-experience-ui` *(`--profile uacrf`)* | Spring Boot `UX01` Operator Portal | `8081` | Portal views for `/control`, `/control/approvals`, `/assess`, `/recover`, `/advisory` |
| `uacrf-chaos-workbench` *(`--profile uacrf`)* | FastAPI Chaos Cloud Simulator | `8490` | Interactive cloud chaos drill UI toggling `Standalone` ↔ `Live UACRF :8080` |

You will run these step-by-step in **Module 4's Hands-On Verification Lab**.
