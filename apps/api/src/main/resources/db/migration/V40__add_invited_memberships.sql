-- Member invitations (docs/adr/0022-member-invitations.md): an invitation is a membership with status INVITED,
-- and its link is an ACCOUNT_SETUP user token. No new table or column; the comments list the new value.
COMMENT ON COLUMN tenant_memberships.status IS 'INVITED is an invitation not accepted yet: offered at sign-in, it becomes ACTIVE when the user first enters the tenant, and it is never chosen as an owner or assignee. INACTIVE members cannot enter the tenant. Values: INVITED, ACTIVE, INACTIVE.';
COMMENT ON COLUMN user_tokens.purpose IS 'What the link does. Values: ACCOUNT_SETUP (the first password of a new business admin or of an invited member, docs/adr/0017 and 0022); CONFIRM_EMAIL and RESET_PASSWORD are planned.';
