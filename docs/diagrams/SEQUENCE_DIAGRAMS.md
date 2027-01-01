# UACRF Sequence Diagrams (End-to-End Message Flows)

> **How to Read This Guide:** Sequence diagrams show **who talks to whom, in exact time order**—from left to right—whenever telemetry enters the platform, an operator approves recovery, or an auditor opens a sealed report.

### Table of Contents
| ID | Sequence Flow | Services Involved |
|---|---|---|
| [`SD-01`](#sd-01-end-to-end-closed-loop-incident-flow-s03---s12) | End-to-End Closed-Loop Incident Flow | `S03` -> `S12` |
| [`SD-02`](#sd-02-two-person-grant-approval--principal-isolation-s01) | Two-Person Grant Approval & Principal Isolation | `S01`, `EDGE01` |
| [`SD-03`](#sd-03-telemetry-adapter-spi-sample_local-fixtures--no-synthetic-fallback-evidence-qualification-s03-s04) | Telemetry Adapter SPI & No-Synthetic-Fallback | `S03`, `S04` |
| [`SD-04`](#sd-04-sole-neo4j-526-projection-58-labels--55-relationships--edge-confirmation-s06) | Sole Neo4j Projection & Ontology Guard | `S06` |
| [`SD-05`](#sd-05-journey-resilience-assessment-path-independence-p5--rs256-envelope-replay-p1-s07) | Path Independence (`P5`) & RS256 Replay (`P1`) | `S07` |
| [`SD-06`](#sd-06-continuous-rules-s05-opa-evaluation-p2-graph-delta--p3-bounded-authorization-s10) | Rules, OPA Policy, `P2` Delta & `P3` Token | `S05`, `S10` |
| [`SD-07`](#sd-07-recovery-execution-allowlisted-adapters-p3-p6-cross-layer-validation--compensation-s11) | Recovery Execution, 8-Layer Validation & Undo (`P6`) | `S11` |
| [`SD-08`](#sd-08-solution-specific-agent-advisors-s09-live-context-grounding-3-role-pipeline--p7-arbitration) | AI Agent Grounding, 3-Role Pipeline & Critic Dissent (`P7`) | `S09`, `S08`, `UX01` |
| [`SD-09`](#sd-09-unified-edge-edge-gateway-8080-zero-trust-oidc-login-delegation-exchange--postgresql-rls-reg-soc2-reg-iso27001-reg-pra) | Unified Edge (`:8080`) OIDC Login, 30s Delegation & PostgreSQL RLS | `EDGE01`, `S01` |
| [`SD-10`](#sd-10-async-kafka-outbox-relay-piiphi-scrubbing--s3-object-lock-worm-reg-gdpr-reg-hipaa-reg-dora) | Kafka Outbox Relay, PII Scrub & WORM Lock | `S03`, `S04`, `S06` |
| [`SD-11`](#sd-11-temporal-durable-recovery-worker-live-opa-bundle-kmsfips-signing--live-cluster-reg-fedramp-reg-pci-reg-nerc) | Temporal Durable Recovery, Live OPA & FIPS KMS | `S10`, `S11` |
| [`SD-12`](#sd-12-external-auditor-assurance-room-regulatory-crosswalk-export-s14--ssdf-provenance) | Watermarked Assurance Rooms & SSDF Provenance | `S14`, `S07`, `S04` |
| [`SD-13`](#sd-13-four-cloud-federated-discovery-cross-cloud-dependency-projection--bounded-recovery-gcp-aws-azure-oci) | 4-Cloud Federated Discovery & Recovery (`GCP`/`AWS`/`Azure`/`OCI`) | `S03`, `S04`, `S06`, `S11` |
| [`SD-14`](#sd-14-dual-gated-keras-3--ray-data--tune--train--serve--drift-demotion-s08--ml-trainer) | Toggle-Gated Keras 3 + Ray Pipeline & Drift Demotion | `S08`, `ml-trainer`, `UX01` |
| [`SD-15`](#sd-15-commercial-lifecycle-signed-cloudevents-webhooks--oscal-112-ssp-s14) | GTM Intake Bridge, 6-Role RACI, Metering & OSCAL `1.1.2` | `WEB01`, `EDGE01`, `S02`, `S14`, `UX01` |
| [`SD-16`](#sd-16-sector-profile-governance--dual-approved-learn---adapt-lifecycle-ux01-edge01-s02-s08) | Sector Profiles & Dual-Approved `Learn -> Adapt` Flow | `UX01`, `EDGE01`, `S02`, `S08` |
| [`SD-17`](#sd-17-customer-journey-capability-binding-impact-approval--business-exposure-rollup-ux01-s02-s05-s07-s14) | Customer Journey -> Capability -> Business Impact Rollup | `UX01`, `EDGE01`, `S02`, `S05`, `S07`, `S14` |

---

## `SD-01`: End-to-End Closed-Loop Incident Flow (`S03` -> `S12`)
*Walks through an entire incident from start to finish: telemetry enters `S03`, gets locked in `S04`, maps onto Neo4j in `S06`, trips a risk rule in `S05`, passes two-person approval in `S10`, recovers & verifies 8 layers in `S11`, and closes a verified lesson in `S12`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Operator as SRE / Service Owner
    participant UX as UX01 Portal (:8080)
    participant EDGE as EDGE01 Gateway (:8080)
    participant S03 as S03 Discovery (:8084)
    participant S04 as S04 Evidence (control-core :8082)
    participant S06 as S06 Graph / Neo4j (control-core :8082)
    participant S05 as S05 Objectives/Rules (control-core :8082)
    participant S10 as S10 OPA/Authority (control-core :8082)
    participant S11 as S11 Recovery/Validation (:8090)
    participant S12 as S08/S12 Learning (control-core :8082)

    Operator->>UX: Trigger telemetry intake / view service health
    UX->>EDGE: POST /v1/telemetry/sample-scenario (or live OTel event)
    EDGE->>S03: Forward with X-UACRF-Actor-Id + X-UACRF-Tenant-Id
    S03->>S04: Emit normalized telemetry & observations
    S03->>S06: Project ontology-checked dependency edges to Neo4j 5.26
    S06-->>UX: Return graphRevision + React Flow topology (CONFIRMED & UNCERTAIN edges)

    S05->>S05: Evaluate Appendix I Core rules -> RiskState = ELEVATED
    Operator->>EDGE: Create RecoveryProposal (Rollback Checkout v43 -> v42)
    EDGE->>S10: POST /v1/policy/proposals -> OPA Rego = APPROVAL_REQUIRED
    Operator->>S10: Distinct approver calls POST /v1/policy/proposals/{id}/approve
    Operator->>S10: POST /v1/policy/proposals/{id}/authorizations (P2 Delta Check)
    S10-->>S11: Signed RS256 BoundedRecoveryAuthorization (single-use nonce)

    S11->>S11: Verify bounds, consume nonce, execute KubernetesLocalRollbackAdapter
    S11->>S11: Run P6 8-Layer Validation DAG (S03/S06/S05/S04/S10/S09 + Journey Probe)
    S11-->>S12: Execution SUCCEEDED -> require LearningItem verification closure
    S12->>S12: Close LearningItem only after verified SHA-256 artifact attached
```

---

## SD-02: Two-Person Grant Approval & Principal Isolation (`S01`)
*Shows strict separation of duties between principal creation, independent human approval, and atomic single-use membership application behind `EDGE01`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Admin as Tenant Admin
    actor Approver as Independent Approver
    actor Manager as Membership Manager
    participant UX as UX01 Customer Admin
    participant EDGE as EDGE01 Gateway
    participant S01 as S01 Identity (control-core :8082)
    participant PG as PostgreSQL (uacrf_core · foundation schema)

    Note over UX,EDGE: EDGE01 blocks /v1/delegations/exchange from external ingress (404)

    Admin->>UX: Admit principal (HUMAN / SYSTEM)
    UX->>EDGE: POST /v1/principals (Idempotency-Key)
    EDGE->>S01: Forward request
    S01->>PG: Insert principal (zero runtime memberships) + outbox
    S01-->>UX: 201 Created

    Approver->>UX: Grant approval decision for target principal
    UX->>EDGE: POST /v1/grants/decisions
    EDGE->>S01: Forward with X-UACRF-Actor-Id
    alt approverId == targetPrincipalId
        S01-->>UX: 403 SELF_APPROVAL_PROHIBITED
    else distinct HUMAN approver
        S01->>PG: Store single-use grant_decision with expiresAt
        S01-->>UX: 201 Created (grantDecisionId)
    end

    Manager->>UX: Apply approved membership
    UX->>EDGE: POST /v1/memberships
    EDGE->>S01: Forward request
    alt managerId == approverId OR managerId == recipientId
        S01-->>UX: 403 SEPARATION_OF_DUTIES_VIOLATION
    else independent manager & unexpired decision
        S01->>PG: Consume grant_decision + insert membership + audit + outbox
        S01-->>UX: 201 Created
    end
```

---

## SD-03: Telemetry Adapter SPI, `SAMPLE_LOCAL` Fixtures & `No-Synthetic-Fallback` Evidence Qualification (`S03`, `S04`)
*Contrasts isolated lab fixtures (`SAMPLE_LOCAL`) with empirical evidence qualification (`QualificationEngine`), blocking non-empirical substitutes and locking proof into WORM storage.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Owner as Service Owner
    participant UX as UX01 Connections / Evidence
    participant EDGE as EDGE01 Gateway
    participant S03 as S03 Discovery (:8084)
    participant S04 as S04 Evidence (control-core :8082)
    participant QE as QualificationEngine
    participant BLOB as WORM Object Store

    Owner->>UX: Load SAMPLE_LOCAL Multi-Cloud & AI Fixture
    UX->>EDGE: POST /v1/telemetry/sample-scenario
    EDGE->>S03: Forward
    S03->>S03: SampleLocalScenarioGenerator stamps SAMPLE_LOCAL / SAMPLE_ONLY
    S03-->>UX: 6 multi-cloud/AI observations + 12 ontology edges

    Owner->>UX: Submit missing evidence item on Evidence Package
    UX->>EDGE: POST /v1/evidence/packages/{id}/items
    EDGE->>S04: Forward with X-UACRF-Actor-Id
    S04->>QE: qualify(itemKey, sourceKind, graphRevision, ttlSeconds, payload)

    alt sourceKind in 9 blocked kinds ("KNOWLEDGE_DOC, ADVISORY_DRAFT, LLM_SUMMARY, RUNBOOK, SAMPLE_LOCAL, SAMPLE_ONLY, SYNTHETIC, SYNTHETIC_FALLBACK, MOCK")
        QE-->>S04: Reject (No-Synthetic-Fallback invariant)
        S04-->>UX: 422 SYNTHETIC_FALLBACK_FORBIDDEN (Probe stays UNKNOWN)
    else graphRevision mismatch OR ttlSeconds <= 0
        QE-->>S04: Return DISQUALIFIED (STALE / EXPIRED)
        S04-->>UX: 200 OK (Package stays MISSING_REQUIRED)
    else Empirical evidence valid & matches revision
        QE-->>S04: Return QUALIFIED + RFC 8785 SHA-256 digest
        S04->>BLOB: Write immutable object_blob (worm_locked = true)
        S04->>S04: Recompute package completeness & emit outbox event
        S04-->>UX: 200 OK (Updated EvidencePackageDto)
    end
```

---

## SD-04: Sole Neo4j 5.26 Projection (`58` Labels / `55` Relationships) & Edge Confirmation (`S06`)
*Demonstrates schema validation (`Neo4jOntology`), atomic PostgreSQL revision tracking, Neo4j `MERGE` projection, and bounded dependency subgraph retrieval.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    participant Caller as S03 Discovery / Graph Client
    participant S06 as S06 Graph (control-core :8082)
    participant ONT as Neo4jOntology Validator
    participant PG as PostgreSQL (uacrf_core · graph schema)
    participant NEO as Neo4j 5.26 Driver

    Caller->>S06: POST /v1/graph/project-edges
    S06->>ONT: Validate every nodeLabel (58), relationshipType (55), and propertyKeys
    alt Unknown label / relationship OR prohibited property (e.g. secret, password)
        ONT-->>S06: Throw IllegalArgumentException
        S06-->>Caller: 422 ONTOLOGY_VIOLATION
    else Valid canonical graph batch
        S06->>PG: Upsert projected_node & projected_edge + compute SHA-256 GraphRevision
        S06->>NEO: Execute Cypher MERGE bounded by tenantId, environmentId & revision
        S06->>PG: Insert integration.outbox_event (graph.revision.published)
        S06-->>Caller: 200 OK (GraphRevisionDto + digest)
    end

    Note over Caller,S06: Read path: UX01 React Flow Dependencies / AI Lineage views
    Caller->>S06: GET /v1/graph/dependencies?focusCanonicalId=...&depth=2&includeUncertain=true
    S06-->>Caller: Bounded subgraph + UNCERTAIN edges + NonCausationNotice
```

---

## SD-05: Journey Resilience Assessment, Path Independence (`P5`) & RS256 Envelope Replay (`P1`, `S07`)
*Captures cross-domain failover path checks (`P5`), independent reviewer separation, RS256 JWS envelope sealing (`P1`), and cryptographic tamper verification on replay.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Owner as Technical Reviewer (Maya)
    actor Indep as Independent Reviewer (Aisha)
    participant UX as UX01 Assess / Report
    participant S07 as S07 Assessment (control-core :8082)
    participant S06 as S06 GraphTopologyQuery
    participant CERT as PathIndependenceCertifier (P5)
    participant SIGN as EnvelopeSigner (P1 / RS256)

    Owner->>UX: Check Correlation-Domain Independence for Checkout paths
    UX->>S07: POST /v1/path-certifications
    S07->>S06: inspectSharedControlPlanes(tenantId, envId, serviceCanonicalId)
    S06-->>S07: Hidden fan-in / SHARED_FATE collisions (KMS_KEY, IDP, DNS)
    S07->>CERT: Compare REGION, ZONE, CLUSTER, IDP, KMS_KEY, DNS, DATA_STORE
    alt Shared IDP / KMS_KEY / REGION / DNS / DATA_STORE
        CERT-->>S07: NOT_INDEPENDENT + witness sharedDomains
    else Disjoint critical domains
        CERT-->>S07: CERTIFIED (or CONDITIONALLY_CERTIFIED)
    end

    Owner->>S07: POST /v1/assessments/{id}/reviews (TECHNICAL = APPROVED)
    Indep->>S07: POST /v1/assessments/{id}/reviews (INDEPENDENT = APPROVED)
    alt actorId == assessorId OR actorId == serviceOwnerId
        S07-->>Indep: 403 SELF_REVIEW_FORBIDDEN
    else distinct independent reviewer & both approved
        S07-->>S07: Update report_status = ISSUED
    end

    Indep->>S07: POST /v1/assessments/{id}/envelopes
    S07->>SIGN: Sign RFC 8785 manifest SHA-256 with RS256 (audience = uacrf-replay-verifier)
    S07-->>UX: DecisionEnvelopeDto (envelopeId, payloadSha256, jwsToken)

    UX->>S07: POST /v1/decision-replays
    S07->>SIGN: Verify RS256 JWS & compare manifest SHA-256
    alt Tampered digest or invalid signature
        S07-->>UX: TAMPER_DETECTED
    else Matching digest & signature
        S07-->>UX: VERIFIED
    end
```

---

## SD-06: Continuous Rules (`S05`), OPA Evaluation, `P2` Graph Delta & `P3` Bounded Authorization (`S10`)
*Details rule triggering (`S05`), live OPA Rego policy gating, two-person approval, `P2` graph-delta invalidation, and short-lived single-use `P3` token issuance.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Proposer as SRE Proposer (Luis)
    actor Owner as Service Owner (Maya)
    participant S05 as S05 Objectives/Rules (control-core :8082)
    participant S10 as S10 Policy Authority (control-core :8082)
    participant OPA as OPA / PolicyEvaluator
    participant P2 as MaterialGraphDeltaClassifier (P2)
    participant SGN as EnvelopeSigner (P3)

    S05->>S05: Evaluate APP-ERR-001 / SEC-AUTH-001 / GOV-TEL-001
    Note right of S05: Stale or missing telemetry strictly produces UNKNOWN

    Proposer->>S10: POST /v1/policy/proposals (scope=1 deployment, reversible=true)
    S10->>OPA: Evaluate policies/baseline.rego
    OPA-->>S10: APPROVAL_REQUIRED (or DENY / RECOMMEND / PREAUTHORIZED)

    Owner->>S10: POST /v1/policy/proposals/{id}/approve
    alt actorId == proposerId
        S10-->>Owner: 403 SELF_APPROVAL_FORBIDDEN
    else distinct approver
        S10-->>Owner: approvalStatus = APPROVED
    end

    Owner->>S10: POST /v1/policy/proposals/{id}/authorizations
    S10->>P2: classify(proposalRev, liveRev, proposalSubgraph, liveSubgraph, blastRadius)
    alt WIDENING / TARGET_CHANGING / FALLBACK_CHANGING / INDETERMINATE
        P2-->>S10: Invalidate authorization
        S10-->>Owner: 409 MATERIAL_GRAPH_DELTA_INVALIDATED
    else IMMATERIAL or NARROWING
        S10->>S10: Derive target/action validationPlanId & compensationPlanId (or apply caller bounds/plan overrides)
        S10->>SGN: Sign BoundedRecoveryAuthorization (RS256, audience, 5m TTL, unique nonce)
        S10-->>Owner: 201 Created (jwsToken + single-use nonce)
    end

    opt Controlled Break-Glass Escalation (/control/approvals -> /v1/policy/break-glass)
        Owner->>S10: POST /v1/policy/break-glass (mfaStepUpVerified=true, TTL <= 120m)
        S10-->>Owner: 201 Grant JWS + postIncidentReviewStatus=PENDING
    end

    opt SLO Objective Import Conflict (/control -> /v1/objectives/import-preview & /import-resolve/{id})
        Proposer->>S05: POST /v1/objectives/import-preview (local vs incoming target)
        S05-->>Proposer: 201 ImportConflict (Keep Stricter / Accept Imported)
    end
```

---

## SD-07: Recovery Execution, Allowlisted Adapters (`P3`), `P6` Cross-Layer Validation & Compensation (`S11`)
*Shows pre-execution kill-switch and nonce checks before calling bounded cloud/Kubernetes adapters and running the 8-layer P6 validation DAG with automatic saga compensation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Operator as Operator
    participant EDGE as EDGE01 Gateway
    participant S11 as S11 Recovery Service (:8090)
    participant ADPT as KubernetesLocalRollbackAdapter (P3)
    participant DAG as CrossLayerValidator (P6)
    participant S05 as S05 Objectives (control-core :8082)
    participant S04 as S04 Evidence (control-core :8082)

    Operator->>EDGE: POST /v1/recovery/executions (BoundedRecoveryAuthorization + optional previousVersion)
    EDGE->>S11: Forward
    S11->>S11: Check Kill Switch, expiry, tenant/env, adapter audience & target allowlist

    alt Kill Switch ACTIVE
        S11-->>Operator: 409 KILL_SWITCH_ACTIVE
    else Target outside allowlist
        S11-->>Operator: 403 TARGET_SUBSTITUTION_FORBIDDEN
    else Consume single-use nonce fails
        S11-->>Operator: 409 NONCE_REPLAY_DETECTED
    else All P3 prechecks passed
        S11->>ADPT: execute(auth, targetCanonicalId, targetVersion)
        ADPT-->>S11: Workload rolled back to target version (or DRY_RUN_SIMULATED)
        S11->>DAG: validateExecution(tenantId, envId, targetCanonicalId, actionType, simulateProbeFailure, !liveExecution)
        DAG->>S05: Query read-only S03 / S06 / S05 / S04 / S10 / S09 health & readiness feeds
        opt uacrf.recovery.validator.synthetic-probe-url configured
            DAG->>DAG: GET synthetic-probe-url (HTTP 2xx journey assertion)
        end
        DAG-->>S11: 8-layer ValidationOutcome (INFRA -> PLT -> APP -> DATA -> SEC -> AI -> SLO -> JOURNEY_PROBE)
        alt Mandatory layers & probe pass
            S11-->>Operator: workflowState = SUCCEEDED
        else Mandatory check or synthetic probe fails
            S11->>S11: Resolve rollbackTarget = req.previousVersion -> auth.compensationPlanId -> baseline-prior-verified
            S11->>ADPT: compensate(auth, targetCanonicalId, rollbackTarget)
            ADPT-->>S11: Restored prior verified snapshot
            S11-->>Operator: workflowState = COMPENSATED
        end
    end
```

---

## SD-08: Solution-Specific Agent Advisors (`S09`), Live Context Grounding, 3-Role Pipeline & `P7` Arbitration
*Illustrates prompt-injection filtering, token budget caps, read-only grounding (`S04`/`S06`/`S07`/`S08`), bounded 3-role checkpointed execution (`EVIDENCE_READER -> RECOVERY_PLANNER -> ADVERSARIAL_CRITIC`), PII scrubbing, and permutation-invariant Critic dissent preservation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Reviewer as Human Reviewer (Daniel)
    participant UX as UX01 Advisory UI
    participant S09 as S09 AdvisoryService (:8092)
    participant GND as S04/S06/S07/S08 Read Feeds
    participant LED as OrchestrationRunService
    participant LLM as EnterpriseLlmGateway
    participant ARB as DeterministicArbiter (P7)

    Reviewer->>UX: Trigger Single-Turn (/advisory/runs) or 3-Role Pipeline (/advisory/runs/coordinated)
    UX->>S09: POST /v1/advisory/runs or /v1/advisory/runs/coordinated
    S09->>S09: Verify Advisory Kill Switch + Injection Firewall + Token Budget

    alt Advisory disabled OR prompt injection matched OR budget exhausted
        S09-->>UX: 409 ADVISORY_DISABLED / 422 PROMPT_INJECTION_BLOCKED / 429 BUDGET_EXHAUSTED
    else Clean bounded request
        S09->>GND: Read-only GET /packages, /dependencies, /assessments, /articles (400ms/1200ms timeout)
        GND-->>S09: GroundedContextSummaryDto (or safe offline ADR-002 fallback)
        opt Coordinated 3-Role Pipeline (/v1/advisory/runs/coordinated)
            S09->>LED: admitRun(maxSteps=3, bounded tokens/cost)
            S09->>LLM: Step 1 EVIDENCE_READER -> checkpoint SHA-256
            S09->>LLM: Step 2 RECOVERY_PLANNER -> checkpoint SHA-256
            S09->>LLM: Step 3 ADVERSARIAL_CRITIC (blockingDissent on gaps/SPOFs/offline feeds) -> checkpoint SHA-256
            S09->>LED: completeRun(runId)
        end
        S09->>ARB: arbitrate(canonically sorted proposals)
        ARB-->>S09: Permutation-invariant outcome (humanReviewRequired=true, suppressedAnyDissent=false)
        S09-->>UX: AdvisoryFindingDto (live citations + V4 coordinatedDetail + Critic Dissent)
    end

    Reviewer->>S09: POST /v1/advisory/findings/{id}/review (KEEP_FOR_REVIEW / EDIT_DRAFT / REJECT_DRAFT)
    Note over S09,UX: criticStatus stays UNRESOLVED — blocking dissent never silently cleared (CI-gated by AgentGoldenRegressionTests / US-04-05)
```


---

## Enterprise & Regulatory Compliance Sequence Diagrams (`Phase E1–E4 Scope`)

## SD-09: Unified Edge (`edge-gateway :8080`) Zero-Trust OIDC Login, Delegation Exchange & PostgreSQL RLS (`REG-SOC2`, `REG-ISO27001`, `REG-PRA`)
*Traces browser PKCE/MFA federation (`@Order(2)`) and Bearer JWT validation (`@Order(1)`) inside the consolidated `edge-gateway` (`:8080`), internal 30-second RS256 delegation via `EdgeProxyController.forwardInProcess`, and PostgreSQL kernel Row-Level Security enforcement via `app.tenant_id`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor User as Enterprise Operator
    participant IDP as Keycloak OIDC / MFA
    participant EDGE as edge-gateway (:8080 Embedded SPA + Portal + /v1/**)
    participant S01 as S01 Identity & Delegation (control-core :8082)
    participant DB as PostgreSQL (RLS Enabled)

    User->>EDGE: Open Control Plane (/) or Portal API (/api/**)
    EDGE->>IDP: @Order(2) OIDC Authorization Code + PKCE + MFA challenge
    IDP-->>EDGE: Signed ID Token & Access JWT (tenant, env, roles) -> Session
    User->>EDGE: UI action (/api/pages/**) OR API call (/v1/** Bearer JWT)
    EDGE->>EDGE: @Order(1) Verify JWT JWKS (or in-process OIDC session -> forwardInProcess)
    EDGE->>S01: POST /v1/delegations/exchange (Internal-Only)
    S01-->>EDGE: Short-lived (30s) audience-bound RS256 delegation JWT
    EDGE->>DB: Forward to control-core/advisory -> SET LOCAL app.tenant_id = :tenant
    DB-->>EDGE: RLS policy restricts rows strictly to tenant/env
```

---

## SD-10: Async Kafka Outbox Relay, PII/PHI Scrubbing & S3 Object Lock WORM (`REG-GDPR`, `REG-HIPAA`, `REG-DORA`)
*Details atomic outbox publication to Kafka/Redpanda after pre-storage PII/PHI scrubbing, immutable S3 Object Lock persistence, and Neo4j reconciliation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    participant Cloud as AWS / GCP / Azure / OCI / OTel Collector
    participant SCRUB as PII/PHI/PAN Scrubber
    participant S03 as S03 Discovery Service
    participant RELAY as Outbox Relay Worker -> Kafka/Redpanda
    participant S04 as S04 Evidence (control-core :8082)
    participant S3 as MinIO / S3 Object Lock (WORM)
    participant S06 as S06 Graph Projector & Drift Scanner

    Cloud->>SCRUB: Stream raw telemetry & spans
    SCRUB->>SCRUB: Redact SSN, Credit Card, PHI & Secrets before storage
    SCRUB->>S03: Normalized anonymized observation batch
    S03->>S03: Persist observation + integration.outbox_event (Atomic TX)
    RELAY->>S03: Poll / CDC unread outbox rows -> Publish CloudEvents to Kafka
    Kafka-->>S04: Consume telemetry event
    S04->>S3: PutObject (Object Lock COMPLIANCE mode + SHA-256)
    Kafka-->>S06: Consume topology edge event
    S06->>S06: Neo4j MERGE + verify checksum vs Postgres (PROJECTED vs DRIFTED)
```

---

## SD-11: Temporal Durable Recovery Worker, Live OPA Bundle, KMS/FIPS Signing & Live Cluster (`REG-FEDRAMP`, `REG-PCI`, `REG-NERC`)
*Connects live OPA Rego policy evaluation, FIPS 140-3 / KMS envelope signing, Temporal durable activity workers, and bounded rollback/compensation.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Approver as Independent Owner
    participant S10 as S10 Policy Authority
    participant OPA as Live OPA Server (baseline.rego)
    participant KMS as Vault / HSM (FIPS 140-3)
    participant TEMP as Temporal Workflow Engine
    participant S11 as S11 Recovery Activity Worker
    participant K8S as Live Kubernetes / Cloud API

    Approver->>S10: Request authorization for approved rollback
    S10->>OPA: POST /v1/data/uacrf/authz/decision
    OPA-->>S10: APPROVAL_REQUIRED + policyHash
    S10->>KMS: Sign P3 BoundedRecoveryAuthorization via FIPS 140-3 key
    S10-->>TEMP: Start RecoveryExecutionWorkflow with single-use token
    TEMP->>S11: Dispatch bounded rollback activity (with heartbeat)
    S11->>K8S: Execute exact revision rollback on allowlisted target only
    TEMP->>S11: Run P6 8-Layer Validation DAG over stability window
    alt Mandatory layer fails
        TEMP->>S11: Trigger durable Compensation Activity -> COMPENSATED
    else All layers healthy
        TEMP-->>S10: Seal final outcome & notify S12 Learning
    end
```

---

## SD-12: External Auditor Assurance Room, Regulatory Crosswalk Export (`S14`) & SSDF Provenance
*Follows CI supply-chain provenance (`CycloneDX`, `Trivy`, `CodeQL`, `Cosign`) into `S14` time-bound watermarked auditor rooms and multi-framework compliance exports.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Auditor as External CPA / Regulator
    participant CI as GitHub CI (SSDF / SLSA)
    participant S14 as S14 Reporting & Assurance Rooms
    participant S07 as S07 DecisionEnvelopes (P1)
    participant S04 as S04 WORM Evidence

    CI->>CI: Generate CycloneDX SBOM, Trivy CVE scan, CodeQL & Cosign sig
    CI->>S14: Register release provenance artifact

    Auditor->>S14: Access time-bound Watermarked Assurance Room (Read-Only)
    S14->>S07: Fetch sealed DecisionEnvelopes & P5 path proofs
    S14->>S04: Fetch WORM qualification bundles & AI 6-aspect evidence
    S14-->>Auditor: Watermarked SOC 2 (CC1-CC9) / DORA / ISO 42001 / HIPAA Crosswalk Pack
```


---

## SD-13: Four-Cloud Federated Discovery, Cross-Cloud Dependency Projection & Bounded Recovery (`GCP`, `AWS`, `Azure`, `OCI`)
*Demonstrates parallel read-only collection across GCP, AWS, Azure, and OCI, WORM storage, Neo4j failover path validation, and bounded multi-cloud action dispatch.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    participant GCP as GCP (Asset Inv + GKE)
    participant AWS as AWS (Config + EKS/ECS)
    participant AZ as Azure (Resource Graph + AKS)
    participant OCI as OCI (Resource Search + OKE + Vault)
    participant S03 as S03 Multi-Cloud Discovery SPI
    participant S04 as S04 Evidence + Cloud WORM Lock
    participant S06 as S06 Neo4j + P5 Certifier
    participant S11 as S11 Recovery Orchestrator (P3/P6)

    par Federated Read-Only OIDC Discovery
        S03->>GCP: Poll Cloud Asset Inventory & GKE Monitoring
        S03->>AWS: AssumeRole -> Poll AWS Config & CloudWatch
        S03->>AZ: Entra Token -> Poll Azure Resource Graph & Monitor
        S03->>OCI: RSA-SHA256 Signature v1 -> Poll OCI Resource Search & APM
    end

    S03->>S03: Normalize events + scrub PII/PHI/secrets
    S03->>S04: Qualify operational & AI evidence + lock in WORM (S3 / GCS / Azure / OCI Retention)
    S03->>S06: Project cross-cloud edges (Service -> CloudResource -> Region -> Provider -> FailureDomain)
    S06->>S06: Validate P5 independence (ensure alternate path in OCI/AWS avoids failed GCP domain)

    Note over S11,OCI: Bounded recovery executes on target cloud only after S10 approval & P2 delta check
    S11->>GCP: (Example) Roll back defective GKE deployment OR shift traffic to healthy AWS/OCI endpoint
    S11->>S11: Run P6 8-layer validation DAG & cross-cloud synthetic journey probe
```

---

## `SD-14`: Dual-Gated Keras 3 + Ray (`Data / Tune / Train / Serve`) & Drift Demotion (`S08` + `ml-trainer`)
*Shows how training is blocked by default until both server and tenant toggles are ON, how Ray Data -> Tune -> Train -> Serve produces a `SHADOW` Model Card, and how live drift automatically demotes risky models back to `SHADOW`.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Operator as ML / SRE Operator
    participant UX as UX01 /models (:8080)
    participant S08 as S08 Knowledge (control-core :8082)
    participant MLT as ml-trainer (:8094 Python)
    participant RAY as Ray ("Data -> Tune -> Train -> Serve")

    Operator->>UX: Flip tenant training toggle ON & launch training job
    UX->>S08: POST /v1/models/training-jobs
    S08->>S08: Check server flag UACRF_ML_TRAINING_ENABLED + tenant toggle

    alt Either toggle is OFF
        S08-->>UX: 403 ML_TRAINING_DISABLED (Zero-assumption safe default)
    else Both toggles ON
        S08->>MLT: POST /v1/train (Keras backend, Ray workers, dataset_ref)
        MLT->>MLT: validate_dataset_ref + load_telemetry_windows (Parquet s3/gs/file or SQL psycopg/sqlite3)
        alt UACRF_ML_REQUIRE_LIVE_DATASET=true on non-live ref or synthetic marker
            MLT-->>S08: 422 LIVE_DATASET_REQUIRED / SYNTHETIC_FALLBACK_FORBIDDEN
            S08-->>UX: 422 Rejected (Zero synthetic model training)
        else Valid live or dev feature window loaded
            MLT->>RAY: 1. Ray Data map_batches + train_test_split
            MLT->>RAY: 2. Ray Tune search ("learning_rate", "hidden_units")
            MLT->>RAY: 3. Ray Train + Keras 3 fit on get_dataset_shard("train")
            MLT->>RAY: 4. Ray Serve deploy ResilienceShadowPredictorDeployment
            RAY-->>MLT: calibration_brier, fairness_gap, drift_score + .keras URI
            MLT-->>S08: Return SHADOW candidate metrics
            S08->>S08: Register ModelCard (promotion_stage = SHADOW)
            S08-->>UX: Show job COMPLETED & SHADOW Model Card
        end
    end

    Operator->>UX: Request promotion (POST /v1/models/{id}/promote)
    UX->>S08: Evaluate reviewer != owner AND Brier <= 0.12 AND Fairness <= 0.05 AND Drift <= 0.15
    Note over Operator,S08: Self-approval (403) or metric failure (409) keeps SHADOW, and live drift > 0.15 auto-demotes back to SHADOW
```

---

## `SD-15`: Commercial Lifecycle, Signed CloudEvents Webhooks & OSCAL `1.1.2` SSP (`S14`)
*Follows enterprise engagement tracking across the 6-role RACI workflow, ERP billing export, SSRF-checked CloudEvents webhooks signed with HMAC-SHA256, and OSCAL `1.1.2` SSP compliance output.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Ops as GTM / Engagement Admin
    participant WEB as Website /ops & s14-bridge (:3000)
    participant EDGE as EDGE01 Gateway (:8080)
    participant S02 as S02 Catalog (control-core :8082)
    participant UX as UX01 Admin Suite / Webhooks
    participant S14 as S14 Reporting (control-core :8082)
    participant WH as Customer HTTPS Webhook Endpoint

    Ops->>WEB: Promote buyer intake request (/api/ops/requests/{id}/promote)
    WEB->>EDGE: POST /v1/reporting/engagements (11 required fields + 6-Role RACI)
    EDGE->>S14: Persist commercial_engagement
    WEB->>EDGE: POST /v1/customer-journeys (Idempotency-Key: intake-{code}-journey)
    EDGE->>S02: Pre-seed buyer criticalJourney for immediate Day-1 onboarding
    Ops->>UX: Add/advance engagement on /settings/admin-suite (6-Role RACI)
    UX->>EDGE: POST /v1/reporting/engagements/{id}/advance
    EDGE->>S14: Verify owner/access/approval RACI assigned -> advance stage

    Ops->>UX: Export OSCAL 1.1.2 System Security Plan
    UX->>S14: GET /v1/reporting/oscal-ssp
    S14-->>UX: OSCAL 1.1.2 SSP JSON

    S14->>S14: Auto-meter MTR-SVC / MTR-ASS / MTR-ARM via MeteringRecorder
    UX->>EDGE: POST /v1/reporting/webhooks (SLACK_BLOCKS / TEAMS_CARD / PAGERDUTY_V2 / CLOUDEVENTS / JIRA_ISSUE / SERVICENOW_INCIDENT)
    UX->>EDGE: POST /v1/reporting/webhooks/{id}/test & /toggle
    S14->>S14: Validate destination URL (block loopback/SSRF) & sign CloudEvent v1.0 (HMAC-SHA256)
    S14->>WH: POST CloudEvent + X-UACRF-Signature header
    S14->>S14: Persist immutable webhook_delivery_log entry
```

---

## `SD-16`: Sector Profile Governance & Dual-Approved `Learn -> Adapt` Lifecycle (`UX01`, `EDGE01`, `S02`, `S08`)
*Walks through configuring one of the 6 NJBEI 2026 critical-sector profiles (`FINANCIAL_SERVICES`, `HEALTHCARE`, `GOVERNMENT`, `TELECOMMUNICATIONS`, `ENERGY_INDUSTRIAL`, `GENERAL_ENTERPRISE`) in `/settings/admin-suite` and completing an independent dual-approved post-incident adaptation in `/knowledge` end-to-end.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Admin as Tenant Admin
    actor Lead as Second Approver
    participant UX as UX01 Portal (:8080)
    participant EDGE as EDGE01 Gateway (:8080)
    participant S02 as S02 Catalog / Sectors (control-core :8082)
    participant S08 as S08 Knowledge / Adapt (control-core :8082)

    Admin->>UX: Select HEALTHCARE (Max Level 2, Dual Approval ON)
    UX->>EDGE: PUT /v1/sectors/profile
    EDGE->>S02: Forward with tenant + X-UACRF-Actor-Id
    S02-->>UX: Persisted sector_template binding + HIPAA/ISO42001 baseline

    Admin->>UX: Propose POLICY_THRESHOLD adaptation on /knowledge
    UX->>EDGE: POST /v1/adaptations/propose
    EDGE->>S08: Store adaptation_proposal (Status = PROPOSED)
    Admin->>S08: Attempt self-approval -> 403 SELF_APPROVAL_FORBIDDEN
    Lead->>UX: Approve adaptation on /knowledge
    UX->>EDGE: POST /v1/adaptations/{id}/decision (APPROVE)
    EDGE->>S08: Verify reviewer != proposer -> APPROVED + outbox event
```

---

## `SD-17`: Customer Journey Capability Binding, Impact Approval & Business Exposure Rollup (`UX01`, `S02`, `S05`, `S07`, `S14`)
*Traces how a registered or promoted service binds to ordered customer journey steps, passes two-person Business Impact Profile approval, automatically emits usage metering, and rolls service SLI/P5 risk upward into executive journey exposure.*

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'background': '#ffffff', 'fontFamily': '"SF Pro Text", -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, sans-serif', 'fontSize': '13px', 'primaryColor': '#ffffff', 'primaryTextColor': '#0f172a', 'primaryBorderColor': '#cbd5e1', 'lineColor': '#64748b', 'secondaryColor': '#eff6ff', 'secondaryBorderColor': '#2563eb', 'tertiaryColor': '#f8fafc', 'tertiaryBorderColor': '#cbd5e1', 'clusterBkg': '#f8fafc', 'clusterBorder': '#cbd5e1', 'edgeLabelBackground': '#ffffff', 'actorBkg': '#ffffff', 'actorBorder': '#059669', 'actorTextColor': '#0f172a', 'activationBkgColor': '#ecfdf5', 'activationBorderColor': '#059669', 'signalColor': '#334155', 'signalTextColor': '#0f172a', 'noteBkgColor': '#fffbeb', 'noteBorderColor': '#d97706', 'noteTextColor': '#78350f', 'labelBoxBkgColor': '#eff6ff', 'labelBoxBorderColor': '#bfdbfe', 'labelTextColor': '#1e3a8a', 'loopTextColor': '#065f46', 'classText': '#0f172a'}, 'flowchart': {'curve': 'basis', 'nodeSpacing': 40, 'rankSpacing': 48, 'padding': 16, 'htmlLabels': true}, 'sequence': {'mirrorActors': false, 'actorMargin': 44, 'messageMargin': 32, 'boxMargin': 10, 'noteMargin': 12}}}%%
sequenceDiagram
    actor Owner as Business / Service Owner
    actor Reviewer as Independent Approver
    participant UX as UX01 (/setup, /journeys/:id, /control)
    participant EDGE as EDGE01 Gateway (:8080)
    participant S02 as S02 Catalog (control-core :8082)
    participant S05 as S05 Objectives Control
    participant S14 as S14 MeteringRecorder

    Owner->>UX: Complete /setup Step 3 (or Bind in /services)
    UX->>EDGE: POST /v1/services + POST /v1/customer-journeys
    S02->>S14: Record PROTECTED_SERVICE_ASSET (MTR-SVC)
    UX->>EDGE: POST /v1/customer-journeys/{id}/steps (ordered step)
    UX->>EDGE: POST /v1/customer-journeys/{id}/capabilities (REQUIRED SERVICE/AGENT)

    Owner->>UX: Author Business Impact ($/hr exposure + population) & Submit
    UX->>EDGE: PUT .../impact-profile -> POST .../impact-profiles/{rev}:submit
    Reviewer->>UX: Approve Impact Profile (reviewerId != authorId)
    UX->>EDGE: POST .../impact-profiles/{rev}:review (APPROVE)

    Owner->>UX: Evaluate service SLI or open Overview / Control
    UX->>EDGE: POST /v1/control/evaluate (verified vs S04) & GET /api/pages/overview
    EDGE->>S05: Evaluate SLI + fetch /v1/customer-journeys/rollups + /v1/policy/status
    EDGE->>S02: Fetch /v1/sectors/profile + /v1/learning/items + /v1/adaptations
    EDGE-->>UX: Render Journey Exposure Rollup ($/hr + P5 SPOF) & live OperatingLandscapeMap status pills
```
