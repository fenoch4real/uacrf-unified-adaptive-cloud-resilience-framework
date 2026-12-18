# S07 Assessment, Path Independence Certification (P5) & Decision Envelopes (P1)

> **Purpose:** Implements the UACRF **Assess** pillar—evaluating whether critical Customer Journeys can survive multi-cloud failure scenarios across 9 fault domains and sealing tamper-evident proof without mutating production workloads.

---

## Service Snapshot

| Service | Module | Port | Owned Database | Exclusive Authority |
|---|---|---|---|---|
| **S07** Assessment & Sealing | `services/control-core` (`assessment` module) | `8082` | `uacrf_core` (`assessment` schema) | 9-domain path certification (`P5`), independent review, RFC 8785 + RS256 `DecisionEnvelope`s (`P1`) |

---

## Core Requirements & Invariants

1. **Read-Only Assessment & Dual Independent Review:** Evaluates journey resilience and enforces strict separation between the assessor, technical reviewer, and independent reviewer (`403 SELF_REVIEW_FORBIDDEN`) prior to marking reports `ISSUED`.

2. **Correlation-Domain Path Independence (`P5`):** `PathIndependenceCertifier` compares primary and alternate recovery paths across `REGION`, `ZONE`, `CLUSTER`, `IDP`, `KMS_KEY`, `DNS`, `DATA_STORE`, `RELEASE`, and `VENDOR`. Shared critical dependencies return `NOT_INDEPENDENT` alongside explicit witness paths rather than falsely claiming redundancy.

3. **Cryptographic Decision Sealing & Replay (`P1`):** Computes canonical RFC 8785 SHA-256 digests (`CanonicalJson`) and signs reports into RS256 JWS `DecisionEnvelope`s (`EnvelopeSigner` / `FipsCryptoProfile`). Historical replay (`POST /v1/decision-replays`) re-verifies signatures and digests (`VERIFIED` vs. `TAMPER_DETECTED`).
