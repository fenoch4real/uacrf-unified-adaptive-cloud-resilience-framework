ALTER TABLE discovery.connector_connection
    ADD COLUMN IF NOT EXISTS external_account_id VARCHAR(160),
    ADD COLUMN IF NOT EXISTS compartment_or_scope VARCHAR(200),
    ADD COLUMN IF NOT EXISTS role_arn_or_profile VARCHAR(255),
    ADD COLUMN IF NOT EXISTS external_id VARCHAR(128),
    ADD COLUMN IF NOT EXISTS regions VARCHAR(255) NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS continuous_enabled BOOLEAN NOT NULL DEFAULT TRUE;
