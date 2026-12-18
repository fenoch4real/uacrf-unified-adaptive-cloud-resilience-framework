-- OPA Production Activation Audit Provenance (S10, NFR-SEC-001, FR-APR-001)
ALTER TABLE policy.recovery_proposal
    ADD COLUMN IF NOT EXISTS evaluation_engine VARCHAR(32) NOT NULL DEFAULT 'JAVA_BASELINE',
    ADD COLUMN IF NOT EXISTS policy_version VARCHAR(80) NOT NULL DEFAULT 'baseline-1.0.0',
    ADD COLUMN IF NOT EXISTS decision_input_digest VARCHAR(80);
