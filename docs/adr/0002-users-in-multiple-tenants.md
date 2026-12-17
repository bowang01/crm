# 0002 Users can belong to several tenants

- Date: 2026-12-17
- Status: Accepted
- Changes the "Tenant identification" row of 0001

## Context
- 0001 derives the tenant from the signed-in user, which assumes each user has one tenant
- Some people work for more than one customer business and should not need a separate email for each

## Decision
- A user is a global sign-in account, unique by email
- TenantMembership links users to tenants and holds the role, team and status for that tenant
- After sign-in the user picks a tenant (skipped when there is only one). The server verifies an active membership and stores the tenant in the session
- Switching tenant repeats the same check and changes the session id
- There is still one app URL

## Consequences
- The role and team must be read from the current membership, never from the user
- The switch-tenant endpoint is the only one that accepts a tenant id from the client
- Listing a user's own memberships happens before a tenant is known, so it is a reviewed exception to the tenant filter
- Deactivating a membership must take effect on sessions that are already open, so membership is checked on every request
- The frontend must clear its cached server data when the tenant changes
- Tests must cover a user with two tenants who tries to reach one tenant's data while signed in to the other
