# UACRF Javadoc & Coding Reference

> **Who this guide is for:** Engineers, code reviewers, security auditors, and technical architects who want to understand both **why** UACRF is designed the way it is and **where** every Java class, REST endpoint, cryptography helper, and database table lives in the codebase.

---

## 1. Big-Picture Reading Guide

UACRF (**Unified Adaptive Cloud Resilience Framework**) is built as an **18-module Apache Maven** workspace (`1` parent POM + `3` shared libraries + `14` Spring Boot `4.1.2` microservices running on **Java 25**).

Instead of dumping all rules and cloud calls into one giant app, UACRF splits the job into three clear layers:

1. **Shared Foundations (`libs/*`)** — Shared data shapes, tamper-proof digital signatures, multi-cloud API signers, PostgreSQL Row-Level Security (RLS), and safe event delivery.
2. **Authoritative Control Plane (`S01`–`S14`)** — Twelve domain services (note `S08`, `S12`, and `S13` live together in `knowledge-service`) where each service owns its own PostgreSQL schema and speaks clean HTTP/JSON or Kafka events.
3. **Zero-Trust Front Door & Portal (`EDGE01`, `UX01`)** — One hardened edge gateway (`8080`) that hides internal service-to-service routes, paired with a Thymeleaf web portal (`8081`).

> [!TIP]
> **New to the project?** Read these files in order, then dive into the [Detailed Training Curriculum](../training/README.md) if you want guided walkthroughs, labs, and quizzes.

| Part | Document | What You Will Learn |
|---|---|---|
| **Part 1** | [Shared Libraries & Core Concepts](01_SHARED_LIBRARIES_AND_CONCEPTS.md) | Canonical schemas, PII blocking, RFC 8785 sealing, RS256 signatures, FIPS 140-3 KMS profiles, PostgreSQL RLS, and the Transactional Outbox |
| **Part 2** | [Core Control Services (`S01`–`S07`)](02_CORE_SERVICES_S01_TO_S07.md) | Multi-tenant identity, service/agent catalog, 4-cloud discovery & PII scrubbing, WORM evidence locking, Neo4j graph projection, deterministic risk rules, and sealed path assessments |
| **Part 3** | [Governance, Recovery, AI, Commercial & UI (`S08`–`UX01`)](03_GOVERNANCE_RECOVERY_AI_AND_EDGE_S08_TO_UX01.md) | OPA Rego & two-person policy gates, Temporal durable recovery sagas, closed-loop learning & shadow math, permutation-invariant AI arbitration, metering/OSCAL reporting, Edge security, and the UI |

---

## 2. How the 18 Modules Connect

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    User["Operator / Auditor / CI"] --> UX01["UX01: experience-ui (:8081)"]
    UX01 --> EDGE["EDGE01: edge-gateway (:8080)"]
    User --> EDGE

    subgraph Core["Trust, Inventory & Risk Engine"]
        S01["S01 identity-service (:8082)"]
        S02["S02 catalog-service (:8083)"]
        S03["S03 discovery-service (:8084)"]
        S04["S04 evidence-service (:8085)"]
        S06["S06 graph-service (:8086)"]
        S05["S05 objectives-service (:8088)"]
        S07["S07 assessment-service (:8087)"]
    end

    subgraph Action["Governance, Recovery, AI & Assurance"]
        S10["S10 policy-service (:8089)"]
        S11["S11 recovery-service (:8090)"]
        S08["S08/12/13 knowledge-service (:8091)"]
        S09["S09 advisory-service (:8092)"]
        S14["S14 reporting-service (:8093)"]
    end

    subgraph Shared["Shared Maven Libraries"]
        L1["uacrf-contracts"]
        L2["uacrf-crypto"]
        L3["uacrf-outbox"]
    end

    EDGE --> Core
    EDGE --> Action
    Core -. uses .-> Shared
    Action -. uses .-> Shared
    S03 --> S04 --> S06
    S06 --> S05 --> S07 --> S10 --> S11
    S09 -. "advice only" .-> S10

    classDef coreStyle fill:#ecfdf5,stroke:#059669,color:#064e3b,stroke-width:1.5px;
    classDef advisoryStyle fill:#eff6ff,stroke:#2563eb,color:#1e3a8a,stroke-width:1.5px;
    class EDGE,S01,S02,S03,S04,S06,S05,S07,S10,S11,S14 coreStyle;
    class User,UX01,S08,S09 advisoryStyle;
```

---

## 3. Complete Module & Port Directory

Every port and Maven coordinate below comes directly from [pom.xml](../../pom.xml) and [Platform-reference.md](../Platform-reference.md).

| ID | Maven Module | Package Root | Default Port | Responsibility in One Sentence |
|---|---|---|---|---|
| `LIB-1` | [`libs/uacrf-contracts`](../../libs/uacrf-contracts) | `io.uacrf.contracts` | Library | Shared canonical records, enums, evidence envelopes, authorization tokens, and Neo4j ontology guardrails |
| `LIB-2` | [`libs/uacrf-crypto`](../../libs/uacrf-crypto) | `io.uacrf.crypto` | Library | RFC 8785 JCS canonical JSON, SHA-256 hashing, RS256 JWS signatures, FIPS KMS profile, AWS/GCP/OCI request signers |
| `LIB-3` | [`libs/uacrf-outbox`](../../libs/uacrf-outbox) | `io.uacrf.outbox` | Library | Thread-local tenant context, PostgreSQL Row-Level Security (`FORCE ROW LEVEL SECURITY`), and leased Kafka outbox relay |
| `S01` | [`services/identity-service`](../../services/identity-service) | `io.uacrf.identity` | `8082` | Tenants, environments, principals, two-person grants, last-admin protection, JWKS, and 30-second delegation JWTs |
| `S02` | [`services/catalog-service`](../../services/catalog-service) | `io.uacrf.catalog` | `8083` | Business services, AI agent workload profiles, customer journeys, shared resources, compute placements, and cloud aliases |
| `S03` | [`services/discovery-service`](../../services/discovery-service) | `io.uacrf.discovery` | `8084` | Multi-cloud inventory & telemetry pollers (`AWS`, `Azure`, `GCP`, `OCI`), continuous stream policies, PII scrubbing, correlation windows |
| `S04` | [`services/evidence-service`](../../services/evidence-service) | `io.uacrf.evidence` | `8085` | No-Synthetic-Fallback telemetry qualification, AI dependency lineage capture, and WORM Object Lock persistence |
| `S06` | [`services/graph-service`](../../services/graph-service) | `io.uacrf.graph` | `8086` | Sole Neo4j `5.26` writer, canonical `58`-node/`55`-relationship ontology enforcement, and anti-tamper drift reconciliation |
| `S07` | [`services/assessment-service`](../../services/assessment-service) | `io.uacrf.assessment` | `8087` | Fault-domain path independence certification, RFC 8785 + RS256 `DecisionEnvelope` sealing, and independent replay checks |
| `S05` | [`services/objectives-service`](../../services/objectives-service) | `io.uacrf.objectives` | `8088` | Service objectives (SLO/RTO/RPO), deterministic Appendix I risk state evaluation, and non-destructive import conflict staging |
| `S10` | [`services/policy-service`](../../services/policy-service) | `io.uacrf.policy` | `8089` | OPA Rego decisions, material graph-delta gating, two-person recovery approvals, break-glass grants, and RS256 single-use tokens |
| `S11` | [`services/recovery-service`](../../services/recovery-service) | `io.uacrf.recovery` | `8090` | Temporal durable recovery workflows, kill switch, dual-gated live cloud adapters, and 8-layer validation with automatic rollback |
| `S08/12/13` | [`services/knowledge-service`](../../services/knowledge-service) | `io.uacrf.knowledge` | `8091` | Knowledge base & closed-loop learning promotions, guarded experiments, Model Cards + drift auto-demotion, dual-gated ML training coordinator, and quantitative shadow math |
| `MLT01` | [`services/ml-trainer`](../../services/ml-trainer) | `uacrf_ml_trainer` (Python) | `8094` | Optional separate Python `3.12` container running **Keras `3.15+` + Ray `2.60+` (`Data`, `Tune`, `Train`, `Serve`)**, disabled by default (`UACRF_ML_TRAINING_ENABLED=false`) |
| `S09` | [`services/advisory-service`](../../services/advisory-service) | `io.uacrf.advisory` | `8092` | Sandboxed multi-provider LLM advisory agents, PII/SSRF guards, orchestration ledger, and permutation-invariant Dissent Arbiter |
| `S14` | [`services/reporting-service`](../../services/reporting-service) | `io.uacrf.reporting` | `8093` | SKU metering, billing-outage isolation, 6-role commercial lifecycle, FinOps, signed webhooks, OSCAL `1.1.2`, and Assurance Rooms |
| `EDGE01` | [`services/edge-gateway`](../../services/edge-gateway) | `io.uacrf.edge` | `8080` | Public API gateway validating OAuth2 Bearer JWTs, enforcing security headers, and hiding internal-only endpoints |
| `UX01` | [`services/experience-ui`](../../services/experience-ui) | `io.uacrf.ui` | `8081` | Server-rendered Thymeleaf web portal (`27` routes + live SSE stream) consuming only the hardened Edge gateway |

---

## 4. Coding Conventions Used Everywhere in UACRF

When you open any Java file in this workspace, you will notice six repeating patterns:

1. **Java Records for Immutable Contracts & DTOs** — Data transfer objects and signed envelopes use `public record ...` so fields cannot be mutated mid-flight before hashing or signing.
2. **Spring Boot `4.1.2` + Explicit JDBC/Flyway (`V1`, `V2`, `V3`)** — Instead of hiding SQL behind heavy ORM magic, services own typed repositories and deterministic Flyway migrations (`12` database-backed services, `35` migrations total).
3. **Every DB Service Has `V2__enable_rls.sql` + `integration.outbox_event`** — Multi-tenant isolation happens inside PostgreSQL itself (`FORCE ROW LEVEL SECURITY`), and domain events publish atomically in the same SQL transaction as state changes.
4. **Zero-Assumption Validation** — Missing telemetry yields `UNKNOWN` (never fake green `NORMAL`); unrecognized Neo4j node labels or PII keys throw exceptions; live cloud recovery requires both `liveModeEnabled` and explicit service-scoped credentials.
5. **Advisory AI Never Holds Write Authority** — `advisory-service` produces ranked recommendations and keeps critic dissent intact, while only `objectives-service`, `policy-service`, and `recovery-service` hold deterministic execution control.
6. **Build & Generate HTML Javadocs via Dockerized Maven (`Java 25`)** — The host workspace builds cleanly using the official Temurin 25 image:

```bash
# Compile all 18 modules (libraries, services, and tests)
docker run --rm -v "$(pwd)":/workspace -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B -T 1C test-compile

# Generate standard HTML API Javadocs into each module's target/site/apidocs/
docker run --rm -v "$(pwd)":/workspace -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B javadoc:javadoc
```

> [!NOTE]
> The VS Code workspace is already pinned to **Java 25** (`temurin-25.jdk`) in `.vscode/settings.json` so IDE indexing, type checking, and Javadoc hover tooltips match [pom.xml](../../pom.xml).
