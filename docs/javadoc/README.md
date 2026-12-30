# UACRF Javadoc & Coding Reference

> **Who this guide is for:** Engineers, code reviewers, security auditors, and technical architects who want to understand both **why** UACRF is designed the way it is and **where** every Java class, REST endpoint, cryptography helper, and database table lives in the codebase.

---

## 1. Big-Picture Reading Guide

UACRF (**Unified Adaptive Cloud Resilience Framework**) is built as a **9-module Apache Maven** workspace (`1` parent POM + `3` shared libraries + `control-core` **Spring Modulith** JVM hosting 9 schema-isolated domains + `3` isolated trust services `S03`/`S11`/`S09` + unified `edge-gateway` combining `EDGE01` APIs & `UX01` SPA/BFF on `:8080`, running on **Java 25**).

Instead of operating 9 tightly-coupled governance CRUD services as separate JVMs, UACRF consolidates the transactional governance core into `control-core` while preserving strict process isolation for security-sensitive boundaries:

1. **Shared Foundations (`libs/*`)** — Shared data shapes, tamper-proof digital signatures, multi-cloud API signers, PostgreSQL Row-Level Security (RLS), and safe event delivery.
2. **Spring Modulith Governance Core (`services/control-core` · `:8082` · 9 `@ApplicationModule`s)** — Houses `identity` (`S01`), `catalog` (`S02`), `evidence` (`S04`), `graph` (`S06`), `objectives` (`S05`), `assessment` (`S07`), `policy` (`S10`), `knowledge` (`S08`/`S12`/`S13`), and `reporting` (`S14`) in one modular JVM with separate per-module Flyway schemas (`FORCE RLS`) and transactional outboxes.
3. **Security-Isolated Trust Pods (`S03`, `S11`, `S09`)** — `discovery-service` (`8084`, read-only external ingestion & Day-1 observability adapters), `recovery-service` (`8090`, destructive cloud mutation & Temporal execution), and `advisory-service` (`8092`, untrusted external LLM egress & Critic arbitration) stay in separate JVMs with independent IAM/network policies.
4. **Unified Zero-Trust Front Door & Portal (`EDGE01` + `UX01`)** — One consolidated gateway (`edge-gateway :8080`) pairing `@Order(1)` stateless Bearer JWT `/v1/**` security with `@Order(2)` OAuth2 PKCE + XOR SPA CSRF serving the air-gapped **React 19 + TypeScript + Tailwind CSS v4 + React Flow** portal (`32` registered routes across `27` views) and in-process BFF routing.

> [!TIP]
> **New to the project?** Read these files in order, then dive into the [Detailed Training Curriculum](../training/README.md) if you want guided walkthroughs, labs, and quizzes.

| Part | Document | What You Will Learn |
|---|---|---|
| **Part 1** | [Shared Libraries & Core Concepts](01_SHARED_LIBRARIES_AND_CONCEPTS.md) | Canonical schemas, PII blocking, RFC 8785 sealing, RS256 signatures, FIPS 140-3 KMS profiles, PostgreSQL RLS, and the Transactional Outbox |
| **Part 2** | [Core Control Services (`S01`–`S07`)](02_CORE_SERVICES_S01_TO_S07.md) | Multi-tenant identity, service/agent catalog, 4-cloud discovery & PII scrubbing, WORM evidence locking, Neo4j graph projection, deterministic risk rules, and sealed path assessments |
| **Part 3** | [Governance, Recovery, AI, Commercial & UI (`S08`–`UX01`)](03_GOVERNANCE_RECOVERY_AI_AND_EDGE_S08_TO_UX01.md) | OPA Rego & two-person policy gates, Temporal durable recovery sagas, closed-loop learning & shadow math, permutation-invariant AI arbitration, metering/OSCAL reporting, Edge security, and the UI |

---

## 2. How the 8 Child Modules (`9` Reactor Artifacts) Connect

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
flowchart LR
    User["Operator / Auditor / CI"] --> EDGE["EDGE01 + UX01: Unified edge-gateway (:8080 · React 19 SPA + BFF + API Proxy)"]

    subgraph Core["control-core Spring Modulith (:8082 · 9 Isolated Schemas)"]
        S01["S01 identity"]
        S02["S02 catalog"]
        S04["S04 evidence"]
        S06["S06 graph"]
        S05["S05 objectives"]
        S07["S07 assessment"]
        S10["S10 policy"]
        S08["S08/12/13 knowledge"]
        S14["S14 reporting"]
    end

    subgraph Isolated["Security-Isolated Trust Pods"]
        S03["S03 discovery-service (:8084)\n4-Cloud + Prom/DD/PD/Traversal"]
        S11["S11 recovery-service (:8090)\nTemporal + Write IAM + P6"]
        S09["S09 advisory-service (:8092)\nExternal LLMs + P7 Arbiter"]
    end

    subgraph Shared["Shared Maven Libraries"]
        L1["uacrf-contracts"]
        L2["uacrf-crypto"]
        L3["uacrf-outbox"]
    end

    EDGE --> Core
    EDGE --> Isolated
    Core -. uses .-> Shared
    Isolated -. uses .-> Shared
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
| `CORE` | [`services/control-core`](../../services/control-core) (`S01`, `S02`, `S04`–`S08`, `S10`, `S12`–`S14`) | `io.uacrf.core.*` | `8082` *(host `8096`)* | Spring Modulith JVM hosting 9 isolated governance domains: identity, catalog, WORM evidence, Neo4j gateway, SLO rules, P1/P5 assessments, OPA policy gate, knowledge/ML coordination, and OSCAL/billing reporting |
| `S03` | [`services/discovery-service`](../../services/discovery-service) | `io.uacrf.discovery` | `8084` | Multi-cloud & observability adapters (`AWS`, `Azure`, `GCP`, `OCI`, `Prometheus`, `Datadog`, `PagerDuty`, `Traversal`, `OTel`), PII scrubbing, correlation windows |
| `S11` | [`services/recovery-service`](../../services/recovery-service) | `io.uacrf.recovery` | `8090` *(host `8095`)* | Temporal durable recovery workflows, kill switch, dual-gated live cloud adapters, and 8-layer validation with automatic rollback |
| `MLT01` | [`services/ml-trainer`](../../services/ml-trainer) | `uacrf_ml_trainer` (Python) | `8094` | Optional separate Python `3.12` container running **Keras `3.15+` + Ray `2.60+` (`Data`, `Tune`, `Train`, `Serve`)**, disabled by default (`UACRF_ML_TRAINING_ENABLED=false`) |
| `S09` | [`services/advisory-service`](../../services/advisory-service) | `io.uacrf.advisory` | `8092` | Sandboxed multi-provider LLM advisory agents, PII/SSRF guards, orchestration ledger, and permutation-invariant Dissent Arbiter |
| `EDGE01` (`UX01`) | [`services/edge-gateway`](../../services/edge-gateway) | `io.uacrf.edge` / `io.uacrf.edge.portal` | `8080` | Unified zero-trust edge gateway & air-gapped **React 19 + TypeScript + Tailwind v4 + React Flow** SPA/BFF (`@Order(1)` Bearer JWT `/v1/**` + `@Order(2)` PKCE OIDC / XOR CSRF `/`, `32` routes across `27` views, SSE live pulse) dispatching cleanly in-process |

---

## 4. Coding Conventions Used Everywhere in UACRF

When you open any Java file in this workspace, you will notice six repeating patterns:

1. **Java Records for Immutable Contracts & DTOs** — Data transfer objects and signed envelopes use `public record ...` so fields cannot be mutated mid-flight before hashing or signing.
2. **Spring Boot `4.1.2` + Explicit JDBC/Flyway (`V1`–`V9` per Schema)** — Inside `control-core`, `ModularFlywayInitializer` executes schema-isolated Flyway histories (`flyway_schema_history_<module>`) so each `@ApplicationModule` keeps independent tables (`foundation`, `catalog`, `evidence`, `graph`, `objectives`, `assessment`, `policy`, `knowledge`, `reporting`) alongside `discovery` and `recovery`.
3. **Every Domain Schema Has `V2__enable_rls.sql` + `<schema>.outbox_event`** — Multi-tenant isolation happens inside PostgreSQL itself (`FORCE ROW LEVEL SECURITY`), and domain events publish atomically in the same SQL transaction as state changes.
4. **Zero-Assumption Validation** — Missing telemetry yields `UNKNOWN` (never fake green `NORMAL`); unrecognized Neo4j node labels or PII keys throw exceptions; live cloud recovery requires both `liveModeEnabled` and explicit service-scoped credentials.
5. **Advisory AI Never Holds Write Authority** — `advisory-service` produces ranked recommendations and keeps critic dissent intact, while only deterministic `objectives`/`policy` rules inside `control-core` and `recovery-service` hold execution control.
6. **Build & Generate HTML Javadocs via Dockerized Maven (`Java 25`)** — The host workspace builds cleanly using the official Temurin 25 image:

```bash
# Compile all 8 child Maven modules (9 reactor artifacts: parent, 3 libraries, 5 services & tests)
docker run --rm -v "$(pwd)":/workspace -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B -T 1C test-compile

# Generate standard HTML API Javadocs into each module's target/site/apidocs/
docker run --rm -v "$(pwd)":/workspace -w /workspace \
  maven:3.9-eclipse-temurin-25 mvn -B javadoc:javadoc
```

> [!NOTE]
> The VS Code workspace is already pinned to **Java 25** (`temurin-25.jdk`) in `.vscode/settings.json` so IDE indexing, type checking, and Javadoc hover tooltips match [pom.xml](../../pom.xml).
