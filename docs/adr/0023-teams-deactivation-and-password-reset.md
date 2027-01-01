# 0023 Teams, deactivating members and password reset

- Date: 2027-01-01
- Status: Proposed
- Changes: ADR 0022 (an invitation can name a team); ADR 0017 (the planned password reset is built)

## Context

- Members can be invited and given a role (ADR 0022), but a business cannot make teams, move somebody to another team, let somebody go or bring them back. docs/domain-model.md already has the rules: a team with members cannot be deleted, changing a member's team moves the team of the records they own, and deactivating a member gives their work to somebody else
- The records a member owns are in many modules (sales, activities, messaging, invoicing, delivery, campaigns, settings). The tenancy module must not reach into their tables
- Nobody can reset a forgotten password. `user_tokens` already holds the one-time set-up links, and the CRM already sends the invitation email through `shared.mail.EmailSender`

## Decision

### Teams

- Admins and members whose role has "manage members" list, add, rename and delete teams at /api/v1/teams. Names are unique in the tenant, case ignored (V41 changes the index, like role names in V39)
- A team with members cannot be deleted (IN_USE): invited and deactivated members count, so no membership points to a deleted team. Deleting locks the team, then counts; joining a team locks it for share first
- A team is marked as having no manager when it has active members and none has a role with team scope
- Changing a member's team (PUT /api/v1/members/{id}/team) moves team_id on the rows they own: customers, leads, projects, quotes, activities, tasks, meetings, files, campaigns, conversations and unsent email files. Invoices, reviews and sent messages keep theirs: their team_id is the owner's team at that time
- Whoever invites may also give the team (ADR 0022 left it out)
- Somebody who is not an admin changes the team only of others whose role is within their own (RoleChangeRule), never their own: joining another team would widen what a team-scoped role sees

### Deactivating and bringing back

- POST /api/v1/members/{id}/deactivate with the successor, an active colleague. Nobody deactivates themselves (CANNOT_DEACTIVATE_SELF); the last active admin cannot be deactivated (ONLY_ADMIN); a non-admin only deactivates members whose role is within their own
- Only open work moves to the successor, with the successor's team: every customer of the member, their open leads, unfinished projects, open tasks and planned meetings (no result saved yet; synced to the successor's calendar, as on a hand-over). Conversations, invoices and reviews follow their record when it moved. A website or platform source that assigned its enquiries to the member assigns them to the successor. Closed leads, completed projects, quotes, activities, sent messages and files stay with the member, whose name stays on them
- GET /api/v1/members/{id}/open-work counts what would move, for the confirmation
- POST /api/v1/members/{id}/reactivate brings the member back with their role and team; the work that moved stays where it went
- Each module moves its own rows: tenancy.spi.MemberWorkListener, called in the transaction after both memberships are locked for update (smaller user id first). Sales runs first (@Order), so the rows that follow a record see where it went. The updates are native SQL with the tenant condition and without the access scope (shared.persistence.OwnedRows), a reviewed exception of docs/architecture.md. No notification or note is written: the deactivation is in the audit log
- Changing the team, deactivating and bringing back go to the audit log as PERMISSION_CHANGE on the membership (fields team or status)

### Password reset

- "Forgot password?" on the sign-in page asks for the email (POST /api/v1/auth/password-reset). The answer is always 204, whether the email has an account or not. An account that may sign in gets a reset link by email: a `user_tokens` row with purpose RESET_PASSWORD, valid for 1 hour, one at a time (a new link ends the older one). An account gets at most one link a minute, and one address may ask 5 times a minute (TOO_MANY_REQUESTS)
- The link is /reset-password#token: the token stays out of server and proxy logs. The page sends it with the new password (POST /api/v1/auth/password-reset/confirm). RESET_LINK_INVALID (410) when the link is unknown, used, replaced or expired
- A new password ends every session of the account on every device, clears failed sign-ins and a lockout, and ends the account's other open links (set-up links too). It goes to the platform audit log as PASSWORD_RESET
- A person who never chose a password (an invited member whose set-up link expired) can use the reset too
- The email comes from the CRM, not from a business, and says it is not monitored

## Consequences

- V41: the team name index ignores case; the comments of user_tokens.purpose and platform_audit_logs.action list the new values. No new table or column
- A module with a new table of owned rows implements MemberWorkListener, or a team change and a deactivation miss it
- The reset email is sent in the request: a known email answers a little slower than an unknown one. Sending it from a background job would store the token in the job table; not done for now
- Without an email provider (local development) the reset email is not sent and there is no link to copy; a platform admin can still send a set-up link only to somebody without a password
- Email confirmation is still missing
- The successor may be any active colleague, whatever the hand-over reach of either role: deactivating is a manager's decision about the whole workload, not a hand-over by the member
- Answers to a quote sent online are still notified to the quote's owner, who may be the deactivated member; the lead, and so its follow-up, moved to the successor
- The confirm endpoint is not rate-limited, like account set-up: the token is random and long, so guessing it is not practical
- Requesting and using a reset link lock the account row first, then its links, so two requests at once cannot make two open links
