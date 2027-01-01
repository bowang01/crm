# 0022 Member invitations

- Date: 2027-01-01
- Status: Proposed
- Changes: ADR 0017 (set-up links also serve invited members; the email it planned for later is sent now)

## Context

- A business gets its first admin from the platform admin (ADR 0017). After that, nobody can add staff: members of a business still cannot be invited from inside it
- ADR 0017 planned the next step: reuse `user_tokens` and the set-up page for invitations. docs/database-schema.md also sketched a `user_invitations` table with its own token, which was never built
- Users are global and can belong to several businesses; role and team live on `tenant_memberships`, whose rows are never removed (unique on tenant and user, deleted rows included)
- Only password sign-in exists. The CRM already sends email through Postmark (`shared.mail.EmailSender`, ADR 0007); without Postmark settings (local development) mail is accepted and not delivered
- Sign-in lists a user's memberships before a tenant is known (the reviewed exception of docs/architecture.md); everything else reads memberships inside one tenant

## Decision

- **Who invites**: admins and members whose role has "manage members". They give a role by the rules of changing a member's role: somebody who is not an admin only gives roles within their own (RoleChangeRule). No team for now: teams are managed in the next step
- **An invitation is a membership with status INVITED**, not a table of its own. It has the role from the start, shows in the members list as Invited, and is left out wherever members are chosen (owners, assignees, mentions, pool assignment), because those read ACTIVE memberships only. It counts as use of its role, so the role cannot be deleted meanwhile
- **The person**: the user with that email (case ignored), or a new user without a password. A user who is deactivated, or an email of a deleted user, cannot be invited (CONFLICT). Somebody who already is a member of the business, invited or deactivated included, gets ALREADY_MEMBER: a deactivated member is brought back, not invited again
- **The link**: a user without a password gets a set-up link (the ADR 0017 token, 7 days, one at a time: a new link ends the older one, also one another business sent). The link goes to the person by email and is shown once to whoever invited, to copy and send another way when the email does not arrive or email is not set up. A user who already has a password gets no link: the email says which business added them and where to sign in
- **Accepting**: the first time the person enters the business after signing in, the membership becomes ACTIVE. Sign-in therefore offers INVITED memberships in the business chooser too. Choosing a password with the link does not touch any business, so accepting never writes across tenants
- **Resend**: for an INVITED membership, a new email; a user without a password also gets a new link, which is shown once again. **Cancel**: for an INVITED membership, the membership is soft-deleted and, for a user without a password, the open set-up links end. Inviting the person again later brings the old row back with the new role
- **The email** is sent after the transaction commits, from the business's name at the CRM's sending address, plain text. A failed send does not undo the invitation: the answer says whether the email was handed to a provider that delivers it (never for the stand-in without a provider, which delivers nothing), and the invitation can be resent
- **Audit**: inviting, resending and cancelling go to the business's audit log as PERMISSION_CHANGE on the membership, with the fields invitation, invitation_resent or invitation_cancelled. No names or emails
- **Errors**: ALREADY_MEMBER (409) is new; everything else reuses existing codes

## Consequences

- No new table; `tenant_memberships.status` gets the value INVITED. The `user_invitations` sketch in docs/database-schema.md is marked as not built
- A person invited by two businesses before choosing a password has one working link: the newest. Either link's password works for both businesses, because the memberships do not depend on the link
- The email needs `crm.public-base-url` for the link; without it the email is not sent and only the copied link works
- Password reset is still missing; it can reuse the same token table and set-up page with a purpose of its own
- Bringing deactivated members back, deactivating and teams come next
