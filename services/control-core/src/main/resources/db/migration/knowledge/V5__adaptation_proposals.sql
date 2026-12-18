-- Closed-Loop Learn->Adapt Proposal Ledger (NJBEI 2026 Appendix A Lifecycle Completion)
CREATE TABLE knowledge.adaptation_proposal (
    proposal_id           UUID PRIMARY KEY,
    tenant_id             UUID NOT NULL,
    environment_id        UUID NOT NULL,
    learning_id           UUID REFERENCES knowledge.learning_item(learning_id),
    artifact_type         VARCHAR(32) NOT NULL
                          CHECK (artifact_type IN ('POLICY_THRESHOLD', 'RUNBOOK', 'FAULT_DRILL')),
    target_ref            VARCHAR(200) NOT NULL,
    rationale             TEXT NOT NULL,
    proposed_payload_json JSONB NOT NULL,
    proposer_id           UUID NOT NULL,
    proposer_name         VARCHAR(120) NOT NULL,
    accountable_owner_id  UUID NOT NULL,
    status                VARCHAR(24) NOT NULL DEFAULT 'PROPOSED'
                          CHECK (status IN ('PROPOSED', 'APPROVED', 'REJECTED')),
    reviewer_id           UUID,
    reviewer_name         VARCHAR(120),
    decision_notes        TEXT,
    created_at            TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at            TIMESTAMPTZ
);

ALTER TABLE knowledge.adaptation_proposal ENABLE ROW LEVEL SECURITY;
ALTER TABLE knowledge.adaptation_proposal FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_adaptation_proposal ON knowledge.adaptation_proposal;
CREATE POLICY tenant_isolation_adaptation_proposal ON knowledge.adaptation_proposal
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL
           OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
