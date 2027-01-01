-- Teams, deactivating members and password reset (docs/adr/0023-teams-deactivation-and-password-reset.md).
-- Team names become unique with case ignored, like role names (V39); the index keeps its name.
DROP INDEX ux_teams_name;
CREATE UNIQUE INDEX ux_teams_name ON teams (tenant_id, lower(name)) WHERE deleted_at IS NULL;

COMMENT ON COLUMN teams.name IS 'Team name. Unique per tenant, case ignored.';
COMMENT ON COLUMN user_tokens.purpose IS 'What the link does. Values: ACCOUNT_SETUP (the first password of a new business admin or of an invited member, 7 days, docs/adr/0017 and 0022), RESET_PASSWORD (a new password for a forgotten one, 1 hour, docs/adr/0023); CONFIRM_EMAIL is planned.';
COMMENT ON COLUMN platform_audit_logs.action IS 'What was done. Values: PLATFORM_ADMIN_CREATED, PLATFORM_LOGIN, TENANT_OPENED, TENANT_STATUS_CHANGED, SETUP_LINK_CREATED, ACCOUNT_SET_UP, PASSWORD_RESET.';
