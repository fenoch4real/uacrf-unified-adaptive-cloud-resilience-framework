-- Toggle-Gated Keras 3 + Ray Distributed ML Training Policy & Job Ledger (FR-ADP-001/002)
CREATE TABLE knowledge.ml_training_policy (
    tenant_id              UUID NOT NULL,
    environment_id         UUID NOT NULL,
    tenant_toggle_enabled  BOOLEAN NOT NULL DEFAULT false,
    keras_backend          VARCHAR(24) NOT NULL DEFAULT 'torch',
    ray_workers            INT NOT NULL DEFAULT 2,
    auto_demote_on_drift   BOOLEAN NOT NULL DEFAULT true,
    updated_by             VARCHAR(120) NOT NULL,
    updated_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, environment_id)
);

CREATE TABLE knowledge.ml_training_job (
    job_id                 UUID PRIMARY KEY,
    tenant_id              UUID NOT NULL,
    environment_id         UUID NOT NULL,
    model_name             VARCHAR(120) NOT NULL,
    model_version          VARCHAR(60) NOT NULL,
    keras_backend          VARCHAR(24) NOT NULL,
    ray_workers            INT NOT NULL,
    epochs                 INT NOT NULL,
    dataset_ref            VARCHAR(220) NOT NULL,
    status                 VARCHAR(32) NOT NULL,
    framework              VARCHAR(120),
    calibration_brier      NUMERIC,
    fairness_gap           NUMERIC,
    drift_score            NUMERIC,
    checkpoint_uri         TEXT,
    model_card_id          UUID REFERENCES knowledge.ai_model_card(model_card_id),
    requested_by           UUID NOT NULL,
    created_at             TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at           TIMESTAMPTZ
);

ALTER TABLE knowledge.ml_training_policy ENABLE ROW LEVEL SECURITY;
ALTER TABLE knowledge.ml_training_policy FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_ml_training_policy ON knowledge.ml_training_policy;
CREATE POLICY tenant_isolation_ml_training_policy ON knowledge.ml_training_policy
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);

ALTER TABLE knowledge.ml_training_job ENABLE ROW LEVEL SECURITY;
ALTER TABLE knowledge.ml_training_job FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_ml_training_job ON knowledge.ml_training_job;
CREATE POLICY tenant_isolation_ml_training_job ON knowledge.ml_training_job
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
