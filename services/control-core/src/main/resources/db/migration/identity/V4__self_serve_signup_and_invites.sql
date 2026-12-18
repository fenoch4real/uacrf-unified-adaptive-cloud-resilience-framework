-- Self-serve tenant signup support & single-use tokenized teammate / external-auditor invitations
CREATE TABLE foundation.tenant_invite (
    invite_id      UUID PRIMARY KEY,
    tenant_id      UUID NOT NULL REFERENCES foundation.tenant(tenant_id),
    environment_id UUID NOT NULL REFERENCES foundation.environment(environment_id),
    invite_kind    TEXT NOT NULL CHECK (invite_kind IN ('TEAMMATE', 'EXTERNAL_AUDITOR')),
    email          TEXT NOT NULL,
    display_name   TEXT NOT NULL,
    suggested_role TEXT NOT NULL,
    token_sha256   TEXT NOT NULL UNIQUE,
    invite_status  TEXT NOT NULL CHECK (invite_status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    invited_by     UUID NOT NULL,
    expires_at     TIMESTAMPTZ NOT NULL,
    accepted_at    TIMESTAMPTZ,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE foundation.tenant_invite ENABLE ROW LEVEL SECURITY;
ALTER TABLE foundation.tenant_invite FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_isolation_policy ON foundation.tenant_invite;
CREATE POLICY tenant_isolation_policy ON foundation.tenant_invite
    USING (NULLIF(current_setting('app.tenant_id', true), '') IS NULL OR tenant_id = NULLIF(current_setting('app.tenant_id', true), '')::uuid);
