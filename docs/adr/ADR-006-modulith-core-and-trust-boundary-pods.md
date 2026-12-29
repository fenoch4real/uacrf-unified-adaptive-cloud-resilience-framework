# ADR-006: Spring Modulith Governance Core & Trust-Boundary Pod Topology

- **Status:** Accepted
- **Summary Description:** Consolidates `9` transactional/governance domains into one **Spring Modulith (`control-core :8082`)** JVM while keeping `3` credential/AI trust-boundary pods (`discovery`, `recovery`, `advisory`), dual-mode edge tiers (`EDGE01`, `UX01`), and `8` purpose-built enterprise infrastructure engines intact for real-world production operation.

## Context
Splitting every bounded domain (`S01`–`S14`) into independent microservices created avoidable operational complexity: extra inter-service serialization latency, container memory bloat, and PostgreSQL connection-pool pressure. Conversely, collapsing *all* services into one runtime process—or removing purpose-built engines in favor of custom Postgres glue—would violate credential separation (`NFR-SEC-003`), untrusted AI/input sandboxing (`ADR-002`), and enterprise production requirements (`P1`–`P7`, OIDC, durable failovers, and multi-hop graph traversal).

## Decision
1. **Consolidated Governance Core (`control-core :8082`):** `identity` (`S01`), `catalog` (`S02`), `evidence` (`S04`), `objectives` (`S05`), `graph` (`S06`), `assessment` (`S07`), `knowledge` (`S08`/`S12`/`S13`), `policy` (`S10`), and `reporting` (`S14`) run in a single Spring Modulith process with separate Flyway/RLS schemas (`V2__enable_rls.sql`), eliminating inter-module RPC sprawl while retaining modular boundaries.
2. **Three Isolated Trust-Boundary Backends (`NFR-SEC-003` & `ADR-002`):**
   - `discovery-service` (`S03 :8084`): Isolates untrusted cloud/OTel ingestion and strictly read-only cloud credentials.
   - `recovery-service` (`S11 :8090`): Isolates optional cloud remediation credentials and runs crash-proof Temporal recovery workers (`P3`/`P6`).
   - `advisory-service` (`S09 :8092`): Isolates external LLM calls, prompt-injection firewalls, and non-majority Critic dissent (`P7`).
3. **Separated Defense-in-Depth Edge Tiers (`EDGE01 :8080` + `UX01 :8081`):** `EdgeSecurityConfig` (`:8080`) enforces stateless OAuth2 Bearer JWT validation and strict `frame-ancestors 'none'` headers for APIs, while `UxSecurityConfig` (`:8081`) isolates browser OAuth2 PKCE sessions, XOR SPA CSRF cookies, and BFF aggregation. Keeping them separate avoids unnecessary breaking changes across Compose, Helm, Playwright E2E, and OCI routing. *(Future option: if extreme single-node edge minimalism is later prioritized, `UX01` static/BFF routes and `EDGE01` `/v1/**` routes can be combined behind ordered `@Order` Spring Security filter chains on `:8080`.)*
4. **Enterprise Infrastructure Engines (`8` Dependencies) & Opt-In ML (`:8094`):** `PostgreSQL 17` (ACID + `FORCE RLS`), `Neo4j 5.26` (`58`-label/`55`-rel `P5`/`P2` traversal), `OPA 1.0.0` (declarative fail-closed Rego), `Temporal 1.25` (durable rollback sagas), `Redpanda/Kafka` (partitioned outbox relay), `Keycloak` (OIDC/PKCE/RBAC), `WORM Object Lock` (immutable `P4`/`P1` audit artifacts), and `OTel Collector` remain standard for actual production deployments, while the Python `Keras 3 + Ray` sidecar (`ml-trainer :8094`) stays opt-in (`mlTrainer.enabled=false`).

## Consequences
- Eliminates unnecessary microservice sprawl (`9` JVMs -> `1` Modulith core) without sacrificing `NFR-SEC-003` least privilege, `ADR-002` AI isolation, or real enterprise durability/compliance.
- Fits comfortably within modest single-host pilot footprints (`24 GB` OCI Ampere A1 runs all `15` containers including `uacrf-website` with headroom to spare) while preserving clean Kubernetes Helm horizontal scaling (`NFR-SCL-001`) for full production deployments.
