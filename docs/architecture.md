# Backend architecture (apps/api)

Status: design. Only the first database migration exists.

## Layers
One Maven module per layer:
- crm-api: HTTP layer only: controllers, security, Spring Boot application class, OpenAPI
- crm-application: use cases, request and response records, interfaces for the data they need
- crm-domain: entities and business rules (e.g. opportunity stage transitions). No Spring; only JPA and Hibernate mapping annotations
- crm-infrastructure: repositories and queries (JPA, JdbcClient), Flyway migrations, sign-in, background jobs
- Tests sit next to the code of each module. Integration tests run on PostgreSQL via Testcontainers

Dependencies point inward: api → application → domain; infrastructure → application and domain.

## Business modules
Every layer has the same packages, one per business module:

| Module | Contents | May use |
| --- | --- | --- |
| shared | Base classes, errors, paging, transactions | nothing |
| tenancy | Sign-in, tenants, members, teams, invitations | shared |
| sales | Leads, accounts, contacts, opportunities | shared, tenancy |
| activities | Activities, tasks, notifications | shared, tenancy, sales |
| compliance | Privacy requests, audit log | shared, tenancy, sales, activities |
| imports | CSV imports (phase 2) | shared, tenancy, sales |

- Leads, accounts, contacts and opportunities are one module, because converting a lead writes all of them in one transaction
- Data is changed only by its own module. When sales needs a change in activities, for example when an account is deleted, sales defines an interface in crm-application and activities implements it, in the same transaction
- Read-only queries may read tables of other modules, for example the name of the owner
- ArchUnit tests check the layers and the "May use" column

## Rules
- Controllers stay thin: no business logic, no repositories or EntityManager. Simple validation on the request records, rules in crm-domain, data access in crm-infrastructure
- Read-only queries select straight into response records; never return entities from the API
- Write paths load the entity, call a domain method (e.g. opportunity.moveTo(stage)), then save
- Transactions start in the use cases of crm-application
- A common entity listener applies the save rules for every business row: it fills tenant_id, created_by_id and timestamps, rejects rows of another tenant and rejects hard deletes
- Set spring.jpa.open-in-view to false, so no query runs while the response is written
- API shapes, pagination and errors: docs/api-conventions.md
- Schema changes: docs/db-migration.md

## Session and tenant
- The cookie `crm_session` holds only the session id. The user id and the current tenant id are stored in the session on the server
- Every request checks the user, membership and tenant against the database, so deactivating one of them, or changing a role, takes effect at once
- A session lasts 8 hours. Changing the password ends the other sessions of the user
- Only the sign-in and switch-tenant endpoints set the current tenant, after checking for an active membership. They also change the session id
- A current-user interface gives the user, tenant, role and team to the rest of the code. Nothing else may decide the current tenant
- Endpoints that work with tenant data refuse requests without a current tenant (TENANT_REQUIRED)
- With several active memberships the user picks a tenant after signing in; with one, it is entered automatically
- Count sign-in attempts in one SQL statement before checking the password; 5 failures lock the user for 15 minutes
- CSRF protection stays on for every request that changes data

## Query filters
Three conditions apply to every query on business data: tenant, soft delete and access scope (docs/domain-model.md). Without a current tenant, queries return no rows.

- Filters must also apply when an entity is loaded by id (applyToLoadByKey)
- Native SQL is not filtered: it must contain the tenant, soft-delete and scope conditions itself, and needs a cross-tenant test
- Never switch off the tenant filter. The scope or soft-delete filter may be switched off only in the reviewed exceptions below, with the reason in a comment

Reviewed exceptions:
- Sign-in reads the memberships of the user who is signing in, before a tenant is known
- Deleting an account ignores the scope for its linked records, because they can belong to colleagues. To find their activities and tasks it also ignores soft delete on contacts and opportunities, because deleting a contact keeps its tasks
- Converting or deleting a lead ignores the scope for its activities and tasks, because they can belong to colleagues and must follow the lead

## Records of one account
Rules that involve several records of an account (one primary contact, no open opportunities when deleting) need the account row locked first, inside a transaction; read the records after that. Always lock before changing other tables, so that requests cannot deadlock. Converting or deleting a lead also locks the lead, always after the account. Adding an opportunity to an account, or an activity or task to a lead, must take the same lock.

## Logging
Request logs leave out the query string because search terms can be personal information. The production proxies (Caddy, nginx) must do the same. Do not log SQL parameters.

## Before the first production deployment
- Configure forwarded headers for the proxies, so the audit log stores the real IP address
- Add a rate limit per IP address to the login endpoint (it needs the real address)
