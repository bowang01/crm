-- Platform admin: opening and suspending businesses, and the set-up link of a new admin (docs/adr/0017).

ALTER TABLE users ADD COLUMN platform_admin boolean NOT NULL DEFAULT false;

COMMENT ON COLUMN users.platform_admin IS 'Whether the user is a platform admin, who opens and suspends businesses (docs/adr/0017). Not a role of any tenant and no membership.';

-- user_tokens exists since V1, unused so far; the set-up link is its first use
COMMENT ON TABLE user_tokens IS 'One-time links for a user. The raw token is never stored. Reached only through users: no tenant_id.';
COMMENT ON COLUMN user_tokens.purpose IS 'What the link does. Values: ACCOUNT_SETUP (the first password of a new admin, docs/adr/0017); CONFIRM_EMAIL and RESET_PASSWORD are planned.';
COMMENT ON COLUMN user_tokens.token_hash IS 'SHA-256 of the token, hex. The token itself is never stored.';
COMMENT ON COLUMN user_tokens.used_at IS 'When the link was used, or replaced by a newer one (UTC). It works only once.';

-- What platform admins did. Not a business table of a tenant, so no tenant_id (docs/adr/0017)
CREATE TABLE platform_audit_logs (
    id                 uuid NOT NULL,
    user_id            uuid,
    action             varchar(60) NOT NULL,
    affected_tenant_id uuid,
    affected_user_id   uuid,
    new_status         varchar(20),
    ip_address         inet,
    occurred_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_platform_audit_logs PRIMARY KEY (id),
    CONSTRAINT fk_platform_audit_logs_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_platform_audit_logs_tenant FOREIGN KEY (affected_tenant_id) REFERENCES tenants (id),
    CONSTRAINT fk_platform_audit_logs_affected_user FOREIGN KEY (affected_user_id) REFERENCES users (id)
);

CREATE INDEX ix_platform_audit_logs_occurred_at ON platform_audit_logs (occurred_at DESC);
CREATE INDEX ix_platform_audit_logs_affected_tenant_id ON platform_audit_logs (affected_tenant_id);
CREATE INDEX ix_platform_audit_logs_user_id ON platform_audit_logs (user_id);

COMMENT ON TABLE platform_audit_logs IS 'Security-relevant actions of platform admins and on accounts set up through their links. Append-only: never changed or deleted.';
COMMENT ON COLUMN platform_audit_logs.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN platform_audit_logs.user_id IS 'Who did it. For PLATFORM_ADMIN_CREATED the admin the api made at start; for ACCOUNT_SET_UP the new admin.';
COMMENT ON COLUMN platform_audit_logs.action IS 'What was done. Values: PLATFORM_ADMIN_CREATED, PLATFORM_LOGIN, TENANT_OPENED, TENANT_STATUS_CHANGED, SETUP_LINK_CREATED, ACCOUNT_SET_UP.';
COMMENT ON COLUMN platform_audit_logs.affected_tenant_id IS 'The business it was about, if any.';
COMMENT ON COLUMN platform_audit_logs.affected_user_id IS 'The user it was about: the admin a set-up link is for.';
COMMENT ON COLUMN platform_audit_logs.new_status IS 'For TENANT_STATUS_CHANGED: the status the business moved to. Values: TRIAL, ACTIVE, SUSPENDED.';
COMMENT ON COLUMN platform_audit_logs.ip_address IS 'The address the request came from, when there was one.';
COMMENT ON COLUMN platform_audit_logs.occurred_at IS 'When it happened.';
