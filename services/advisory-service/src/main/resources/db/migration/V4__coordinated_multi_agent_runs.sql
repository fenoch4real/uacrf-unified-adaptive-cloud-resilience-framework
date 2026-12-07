ALTER TABLE advisory.advisory_finding
    ADD COLUMN IF NOT EXISTS orchestration_run_id UUID,
    ADD COLUMN IF NOT EXISTS arbitration_outcome_json JSONB,
    ADD COLUMN IF NOT EXISTS role_proposals_json JSONB,
    ADD COLUMN IF NOT EXISTS role_outputs_json JSONB,
    ADD COLUMN IF NOT EXISTS grounding_summary_json JSONB;
