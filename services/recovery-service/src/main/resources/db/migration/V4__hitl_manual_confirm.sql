-- Human-in-the-Loop (HITL) recovery proposal & manual verification tracking
ALTER TABLE recovery.recovery_execution
    ADD COLUMN IF NOT EXISTS execution_mode VARCHAR(32) NOT NULL DEFAULT 'DRY_RUN_SIMULATED',
    ADD COLUMN IF NOT EXISTS hitl_status VARCHAR(40) NOT NULL DEFAULT 'PROPOSED_AWAITING_HUMAN',
    ADD COLUMN IF NOT EXISTS hitl_confirmed_by VARCHAR(120),
    ADD COLUMN IF NOT EXISTS hitl_confirmed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS hitl_verification_notes TEXT;
