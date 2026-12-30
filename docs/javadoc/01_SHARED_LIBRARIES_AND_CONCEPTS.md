# Part 1 — Shared Libraries & Core Concepts (`libs/*`)

> **Plain-English Summary:** Before any service can talk about an outage, prove a log isn't forged, or safely run in a multi-customer database, every service needs to share the exact same **vocabulary**, **digital locks**, and **database fences**. Those live in UACRF's three shared Maven libraries.

---

## 1. `uacrf-contracts` — Shared Vocabulary & Strict Guardrails

**Maven Module:** [`libs/uacrf-contracts`](../../libs/uacrf-contracts) (`io.uacrf:uacrf-contracts`)  
**Packages:** `io.uacrf.contracts`, `io.uacrf.contracts.authority`, `io.uacrf.contracts.evidence`, `io.uacrf.contracts.graph`

### Why It Exists (The Everyday Analogy)
Imagine fourteen airport teams where one team calls an emergency `"RED"`, another calls it `"CRITICAL"`, and a third writes passenger Social Security numbers into luggage tags. Chaos follows immediately.  
`uacrf-contracts` prevents that by acting as the **single rulebook and dictionary** compiled into `control-core` and every isolated trust pod.

### Key Classes & Records

#### `CanonicalEnums` (`io.uacrf.contracts`)
Defines the two foundational finite state vocabularies shared across telemetry ingestion, qualification, rules, and assessments:

| Enum | Values | Plain-English Meaning |
|---|---|---|
| `RiskState` | `UNKNOWN`, `NORMAL`, `GUARDED`, `ELEVATED`, `CRITICAL` | How healthy a service or customer journey is. Note `UNKNOWN` comes first on purpose: if telemetry is stale or missing, UACRF fails closed to `UNKNOWN`, never guessing `NORMAL`. |
| `EvidenceQualificationState` | `VERIFIED`, `PROVISIONAL`, `REJECTED` | Whether incoming cloud telemetry passed authenticity, schema, freshness, and graph-binding checks. Only `VERIFIED` data can move rules into safe states. |

#### `CanonicalEvidenceEvent` & `Provenance` (`io.uacrf.contracts.evidence`)
Represents a normalized telemetry fact after scrubbing and signature checks. Pairing the observation with an immutable `Provenance` record guarantees downstream services know **who** emitted the signal, **when**, from **which** cloud/collector, and its cryptographic digest.

#### `BoundedRecoveryAuthorization` (`io.uacrf.contracts.authority`)
Source: [`BoundedRecoveryAuthorization.java`](../../libs/uacrf-contracts/src/main/java/io/uacrf/contracts/authority/BoundedRecoveryAuthorization.java)

Think of this immutable Java `record` as an **armored, single-use airline boarding pass for automation** (implementing Patent 3 / Appendix D.5). Even if a recovery worker gets tricked or receives a stale message, it cannot go beyond the limits baked into this signed token:

| Field Group | Exact Fields | Why It Exists |
|---|---|---|
| **Identity & Action** | `schemaVersion`, `authorizationId`, `candidateActionId`, `actionType`, `targetCanonicalIds` | Locks *exactly which* recovery action (`scale`, `failover`, `rollback`) may touch *which* exact canonical node IDs |
| **Tenant & Graph Pin** | `tenantId`, `environmentId`, `graphRevision`, `subgraphDigest` | Stops cross-tenant accidents and ensures topology hasn't silently changed since policy approved the action |
| **Blast-Radius Caps** | `maximumTargets`, `maximumTrafficPercentage`, `prohibitedOperations` | Hard ceilings on how many nodes or how much traffic percent a single run can move, plus explicit banned actions |
| **Safety Plans & Audit** | `validationPlanId`, `compensationPlanId`, `policyDecisionId`, `approvalDecisionIds` | Binds the required 8-layer health check, automatic rollback plan, OPA policy verdict, and human approval records |
| **Replay Protection** | `audience`, `nonce`, `issuedAt`, `expiresAt` | Short TTL + one-time `nonce` consumed atomically in PostgreSQL (`recovery.consumed_nonce`) so a token can never be replayed |

#### `Neo4jOntology` (`io.uacrf.contracts.graph`)
The Neo4j dependency graph is UACRF's map of how cloud servers, AI models, databases, identities, and customer journeys depend on one another. Left unchecked, teams invent random node labels or accidentally push emails/IPs into graph attributes.

`Neo4jOntology` locks down the entire graph schema in code:
- **`NodeLabel` enum (`58` labels)** across `10` domain groups (infrastructure, compute, storage, database, messaging, network, identity/security, application/journey, AI workloads/models, resilience/control).
- **`RelationshipType` enum (`55` types)** defining the only permitted directed edges (for example, depends-on, executes-on, protected-by, trains-with).
- **Guard Methods:**
  - `requireNodeLabel(String)` — Rejects any unregistered node label before writing to Neo4j.
  - `requireRelationshipType(String)` — Rejects any unregistered edge type.
  - `validatePropertyKeys(Map<String, ?>)` — Inspects property names and **throws immediately** if a caller tries to store PII keys (such as email, phone, SSN, token, or user credentials) inside Neo4j properties.

---

## 2. `uacrf-crypto` — Tamper-Proof Sealing, FIPS Profiles & Cloud Signing

**Maven Module:** [`libs/uacrf-crypto`](../../libs/uacrf-crypto) (`io.uacrf:uacrf-crypto`)  
**Package:** `io.uacrf.crypto`

### Concept 1: Why Normal JSON Breaks Digital Signatures (`CanonicalJson`)
Suppose Service A hashes `{"b":2,"a":1}` and Service B hashes `{"a": 1, "b": 2}`. They carry the exact same meaning, yet whitespace or field order changes the SHA-256 hash completely!  
**RFC 8785 JSON Canonicalization Scheme (JCS)** solves this by sorting keys, stripping optional whitespace, and normalizing numbers so two computers anywhere in the world get the **exact same byte array** every time.

- `CanonicalJson.canonicalizeBytes(Object)` — Converts any DTO/record into deterministic UTF-8 RFC 8785 bytes.
- `CanonicalJson.sha256Hex(byte[])` / `digestObject(Object)` — Computes lowercase SHA-256 hex digests used in `DecisionEnvelope`, evidence receipts, and replay checks.

### Concept 2: Detached Cryptographic Receipts (`EnvelopeSigner`)
Once an object is canonicalized, `EnvelopeSigner` seals it with **RS256 JWS (JSON Web Signatures)** using Nimbus JOSE+JWT (`10.0.2`).

- `generateEphemeralRsaKey()` / `loadOrGeneratePersistentRsaKey(...)` — Supports both dev/test ephemeral keys and persistent mounted keys across restarts.
- `parsePkcs8Pem(String)` — Loads standard PEM-encoded private keys.
- `sign(byte[])` / `verify(String jws, PublicKey)` — Produces verifiable RS256 signatures and detects even a single changed character (`TAMPER_DETECTED`).

### Concept 3: Hardware-Ready Key Hygiene (`FipsCryptoProfile`)
Regulated environments (such as FedRAMP / FIPS 140-3) enforce stronger cryptography than generic SaaS defaults. `FipsCryptoProfile` provides:
- **`FIPS_MIN_RSA_KEY_BITS = 3072`** — Rejects weaker keys when strict FIPS profile compliance is checked (`assertKeyCompliant(...)`).
- **`KmsKeyProvider` abstraction** & `generateKey(...)` — Clean seam so software dev keys can swap cleanly for hardware-backed KMS/HSM keys without rewriting calling services.

### Concept 4: Zero-Dependency Multi-Cloud Request Signers
Instead of pulling gigantic multi-hundred-megabyte SDK dependency trees into every service just to authenticate REST polls, `uacrf-crypto` implements native cryptographic request signers for all four hyperscalers:

| Class | Cloud | Mechanism Implemented | Security Highlight |
|---|---|---|---|
| `AwsSigV4SignerSupport` | **AWS** | `AWS4-HMAC-SHA256` canonical request + derived date/region/service signing key | Signs STS, Resource Explorer 2, CloudWatch, EC2/ECS/EKS calls cleanly |
| `GcpOAuthAssertionSupport` | **Google Cloud** | `signServiceAccountAssertion(...)` JWT assertion + `isUnsafeEgressHost(...)` | Prevents SSRF by blocking link-local metadata / unsafe hosts before token exchange |
| `OciRequestSignerSupport` | **Oracle Cloud (OCI)** | HTTP Signature `rsa-sha256` supporting both PKCS#1 and PKCS#8 private keys | Handles OCI `(request-target)`, `date`, `host`, and `x-content-sha256` headers |

---

## 3. `uacrf-outbox` — Database Tenant Walls & Guaranteed Event Delivery

**Maven Module:** [`libs/uacrf-outbox`](../../libs/uacrf-outbox) (`io.uacrf:uacrf-outbox`)  
**Package:** `io.uacrf.outbox`

### Concept 1: PostgreSQL Row-Level Security (`FORCE ROW LEVEL SECURITY`)
Checking `WHERE tenant_id = ?` in application Java code is fragile—one forgotten query exposes Customer A's incident data to Customer B.  
UACRF puts the lock **inside PostgreSQL itself**:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    participant Req as HTTP Request ("X-Tenant-Id / JWT")
    participant Ctx as "TenantContext"
    participant DS as "TenantRlsDataSource"
    participant PG as "PostgreSQL (FORCE RLS)"

    Req->>Ctx: Bind current tenant UUID
    Req->>DS: Borrow JDBC connection
    DS->>PG: TenantRlsSession.bindTenant("SET LOCAL app.tenant_id = ...")
    PG->>PG: RLS policy filters every SELECT/INSERT/UPDATE/DELETE
    Req-->>DS: Transaction commits & connection returns
    DS->>PG: TenantRlsSession.clear()
    Ctx-->>Req: Clear ThreadLocal
```

- `TenantContext` — Holds the active tenant ID on the current thread safely.
- `TenantRlsDataSource` + `TenantRlsAutoConfiguration` — Wraps the Spring `DataSource` automatically so every connection binds `app.tenant_id` before queries run and clears it on close.
- `TenantRlsSession.bindTenant(...)` / `clear(...)` — Executes the underlying session binding (`SET LOCAL` / GUC reset).
- Paired with `V2__enable_rls.sql` in every stateful service (enabled with `ALTER TABLE ... ENABLE ROW LEVEL SECURITY` and `FORCE ROW LEVEL SECURITY` so even table owners cannot skip tenant filtering when `app.tenant_id` is active).

### Concept 2: The Transactional Outbox & Lease Fencing
Suppose `control-core` (`policy` module) commits an approval to PostgreSQL, then tries to send a Kafka message—and crashes right in between. The database says "approved," but Kafka never heard about it!  
The **Transactional Outbox** fixes this in three steps:

1. Write the domain row *and* an `integration.outbox_event` row in the **same SQL transaction** (`integration.outbox_event` is created in each module's `V1__init_*.sql`). Either both save, or neither saves.
2. `OutboxKafkaRelay.relayPendingBatch(...)` claims pending rows in the background using short time-bounded leases so two pods don't double-publish the same event.
3. `OutboxRelayPolicy` calculates exponential retry timestamps (`computeNextAttemptAt(...)`) and verifies active leases (`isLeaseActive(...)`), backed by `OutboxEventRecord`.
