# 0017 Platform admin: opening and suspending businesses

- Date: 2026-12-25
- Status: Proposed

## Context

- A production database starts empty. Only the dev profile creates businesses and users (DevDataSeeder), so nobody could sign in to a new production deployment
- The CRM is sold to a few businesses at first. Opening each one by hand, by the operator of the CRM, is easier to control than a public sign-up page
- `tenants.status` already knows TRIAL, ACTIVE and SUSPENDED, and sign-in, sessions, jobs and the public webhooks already leave out SUSPENDED tenants. Nothing changes the status yet
- Users are global (`users`), and roles live on `tenant_memberships`. The Admin role of a tenant can do everything inside that tenant, but nothing across tenants
- There are no invitations, no password setting and no password reset yet (docs/database-schema.md describes `user_invitations` and `user_tokens`, which were never built)
- `audit_logs.tenant_id` is required: the audit log belongs to one tenant
- Privacy Act 2020: the operator of the platform has no reason to read the customers, leads or invoices of the businesses, and should not be able to

## Decision

### Who

- **A platform admin is a user with a platform flag**, `users.platform_admin`, not a role of any tenant. A platform admin is not a member of any business because of it; the same person can still be invited to a business like anybody else, with the role that business gives them
- **The first platform admin comes from the environment.** At start, when no platform admin exists, the api reads `CRM_PLATFORM_ADMIN_EMAIL`, `CRM_PLATFORM_ADMIN_NAME` and `CRM_PLATFORM_ADMIN_PASSWORD`:
  - no user with that email: a user is created with that password and the flag
  - a user with that email: it gets the flag, and its password stays; a user who never chose one (an unused set-up link) gets the password of the values; a deactivated user stops the start with an error, so no admin is made who cannot sign in
  - once a platform admin who can sign in exists (active, with a password), the values are ignored, so a changed or forgotten secret never replaces anybody
  - without the values nothing happens, and the platform area stays unreachable
  - the same values in every environment, so the start works the same way locally and in production: in production they come from the GitHub environment `production` (ADR 0016), in development from `.env` through docker-compose.yml. The invented development data has no platform admin, and the one-click accounts of the development sign-in page do not include one, because its password is not the seed password
- **Further platform admins are not managed in the app for now**: there is one operator. A second one is made by setting the flag by hand, an audited step outside the app

### What

- **Platform area**: `/platform` in the web app, `/api/v1/platform/**` in the api (new package `tenancy.platform`). Only a signed-in platform admin passes; a member of a business who is not a platform admin gets 403, and a platform admin gets nothing of a business they are not a member of
- **List of businesses**: name, status, plan, created at, number of active members, and the name and email of their admins (the contact of the operator). Paginated, searchable by name. Nothing else of a business: no customers, leads, projects, invoices or settings
- **Open a business**: name, time zone (default Pacific/Auckland), status TRIAL or ACTIVE, and its first admin (name and email). `TenantProvisioningService` creates the tenant as today (roles, settings, stages), then the admin's user (new, without a password) and an ACTIVE membership with the Admin role
- **First admin's password: a set-up link.** Opening a business makes a one-time link for its admin, valid for 7 days. The platform area shows it once, to be copied and sent to the admin, because email is not configured yet; later the same link goes out by email. The admin opens it, chooses a password and signs in. The platform admin never sees or sets anybody's password. A new link can be made while the admin has not set a password yet, which ends the old one
  - stored in `user_tokens` (docs/database-schema.md, made in V1 and unused until now): the SHA-256 hash of the token, never the token, with its purpose (`ACCOUNT_SETUP`), expiry and use. Looked up before any tenant is known: reviewed exception, the table has no tenant_id
  - the token travels in the page address after `#` and in the body of `POST /api/v1/auth/account-setup`, never in a path or query string, so no proxy logs it
  - an email that already has an account with a password gets no link: the membership is added and the person signs in as before
- **Suspend and reactivate**: a platform admin moves a business between ACTIVE or TRIAL and SUSPENDED. Suspended, its members cannot sign in or switch to it, and its jobs and public addresses stop: campaigns, mail, lead intake and the Xero webhook already checked the status; this decision adds the online quote answer, review links, task reminders, the Outlook sync and the invoice sync. Unsubscribe links keep working, because a person may always stop marketing mail. Moves: a trial becomes active, either is suspended, a suspended one comes back as trial or active; an active business does not go back to trial. Members who are signed in lose access with their next request (the session checks the membership and status on every request). No data is deleted. Deleting a business is not part of this decision

### Records and security

- **Platform audit log**: a new table `platform_audit_logs` without tenant_id (actor, action, tenant affected, time, address): sign-in of a platform admin, opening, suspending and reactivating a business, making a set-up link. It is not a business table of a tenant, so it is the reviewed exception to "every business table has tenant_id". The first password chosen with a set-up link is recorded there too. The business's own audit log stays for what its members do
- **Reading across tenants** (the list, member counts, admins) is plain SQL in `tenancy.platform`, a new reviewed exception in docs/architecture.md. The existing ArchitectureTests rules already keep the other modules out of tenancy's packages other than `tenancy.spi`
- The platform admin signs in on the normal sign-in page. Without memberships they go straight to `/platform`; with memberships the business chooser also shows "Platform"
- Two-factor sign-in for platform admins is left for later; until then the password must be long and only kept in GitHub

## Consequences

- A production deployment can be used: set the three values, deploy, sign in, open the first business and send its admin the link
- Members of a business still cannot be invited from inside it, and nobody can reset a forgotten password: the next step reuses `user_tokens` and the set-up page for invitations and password reset
- One more flag on users, one new table (`platform_audit_logs`; `user_tokens` exists since V1 and gets its first use), one more reviewed exception, a new page area with its own texts
- The env password is only the first platform admin's starting password. Changing it needs a password change page, which comes with password reset
- Not done: self sign-up, plans and billing, deleting a business, a platform admin reading a business's data for support
