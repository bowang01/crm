# Backend architecture (apps/api)

Status: skeleton. The application starts and runs the first migration; no business module exists yet. Library choices and their reasons: docs/adr/0001-initial-architecture.md

## Project
- One Maven project in apps/api, root package nz.co.fernwork.crm
- Flyway migrations: src/main/resources/db/migration
- Tests sit in src/test/java. Integration tests run on PostgreSQL via Testcontainers

## Packages
Top-level packages are business modules; inside a module there is one package per model. A model is an aggregate, not a table: child tables live with their parent (quote lines in quote, stage history in lead).

```
nz.co.fernwork.crm
├── CrmApplication.java
├── shared/            web (errors, paging), persistence (base entity, filters, tenant resolver), security (current user), audit
├── tenancy/           auth, tenant, member, team, role, invitation
├── settings/          tenantsettings, lifecyclestage, leadsource, enquirytype, pricelist, standardquote
├── sales/
│   ├── customer/
│   ├── lead/
│   │   ├── Lead.java                  entity with its rules (moveTo, win)
│   │   ├── LeadStageHistory.java      child table
│   │   ├── LeadController.java        HTTP endpoints
│   │   ├── LeadService.java           write paths, transactions
│   │   ├── LeadQueries.java           read paths: lists and details as records
│   │   ├── LeadRepository.java        package-private Spring Data interface
│   │   ├── CreateLeadRequest.java     request and response records
│   │   └── LeadResponse.java
│   ├── quote/
│   ├── project/
│   └── spi/           the only package of sales that other modules may use
├── activities/
├── compliance/
└── imports/
```

| Class | Does | Must not |
| --- | --- | --- |
| Controller | Validate the request, call the service or queries, return a record | Hold business logic, use a repository or EntityManager |
| Service | Start the transaction, load the entity, call its methods, save | Return entities |
| Queries | Read-only JPQL selected into records, paginated | Change data |
| Entity | Business rules as methods | Have public setters or access the database |
| Repository | Load and save the entity | Be public |

- No interface + impl pairs. Interfaces only where there is more than one implementation or a dependency has to point the other way: the spi packages, and outside systems such as email and file storage
- A model with only a few simple reads may keep them in its service; split them into a Queries class as soon as lists get filters
- Cross-module code goes through the spi package of the other module. Two kinds: services the module offers (e.g. sales.spi.LeadLookup, called by activities), and interfaces the module calls and others implement (e.g. sales.spi.CustomerDeletionListener, implemented by activities)
- Tests mirror the packages: entity rules as plain unit tests, endpoints as integration tests on Testcontainers with a cross-tenant case

## Business modules
The code is split into business modules, one top-level package each under nz.co.fernwork.crm:

| Module | Contents | May use |
| --- | --- | --- |
| shared | Base classes, errors, paging, transactions | nothing |
| tenancy | Sign-in, tenants, members, teams, roles, invitations | shared |
| settings | Tenant settings, lifecycle stages, lead sources, enquiry types, price list and standard quotes | shared, tenancy |
| sales | Customers, leads, quotes, projects | shared, tenancy, settings |
| activities | Activities, tasks, meetings, files, notifications | shared, tenancy, sales |
| compliance | Privacy requests, audit log | shared, tenancy, sales, activities |
| imports | CSV imports | shared, tenancy, settings, sales |

- Customers, leads, quotes and projects are one module, because winning a lead writes the lead, the project and the customer in one transaction
- Phase 2 adds its own modules (pool, inbox, messaging, campaigns, invoicing, calendar); their rows go in this table when they are designed
- Data is changed only by its own module. When sales needs a change in activities, for example when a customer is deleted, sales defines an interface in sales.spi and activities implements it, in the same transaction
- Read-only queries may read tables of other modules, for example the name of the owner
- ArchitectureTests (ArchUnit) checks that controllers use no repositories or EntityManager, that no controller method returns an entity (also inside generics such as List or ResponseEntity), that repositories are not public, that entities, mapped superclasses and embeddables have no public setters, and that nothing imports com.fasterxml.jackson except its annotation package (Spring Boot 4 uses Jackson 3, tools.jackson)
- The rules for the "May use" column and for using other modules only through their spi package are added with the first business module

## Rules
- Controllers stay thin: no business logic, no repositories or EntityManager. Simple validation on the request records, rules in the entities, data access in repositories and query classes
- Read-only queries are JPQL selected straight into records (select new ...), so the tenant, scope and soft-delete conditions apply; never return entities from the API. JdbcClient is only for complex reports
- Write paths load the entity, call a domain method (e.g. lead.moveTo(stage)), then save
- Transactions start in the service that handles the request, never in controllers
- Hibernate `@TenantId` on the base entity fills tenant_id on insert and refuses changes to rows of another tenant. A common entity listener fills created_by_id and the timestamps and rejects hard deletes
- Set spring.jpa.open-in-view to false, so no query runs while the response is written
- API shapes, pagination and errors: docs/api-conventions.md
- Schema changes: docs/db-migration.md

## Session and tenant
- The cookie `crm_session` holds only the session id. The user id and the current tenant id are stored in the session on the server
- Every request checks the user, membership and tenant against the database, so deactivating one of them, or changing a role, takes effect at once
- A session lasts 8 hours. Changing the password ends the other sessions of the user
- Only the sign-in and switch-tenant endpoints set the current tenant, after checking for an active membership. They also change the session id
- A current-user interface gives the user, tenant, role (with its scope and switches, loaded from the roles table) and team to the rest of the code. Nothing else may decide the current tenant
- Endpoints that work with tenant data refuse requests without a current tenant (TENANT_REQUIRED)
- With several active memberships the user picks a tenant after signing in; with one, it is entered automatically
- Count sign-in attempts in one SQL statement before checking the password; 5 failures lock the user for 15 minutes
- CSRF protection stays on for every request that changes data (`csrf.spa()`: token in a cookie that the frontend sends back in a header)

## Query filters
Three conditions apply to every query on business data: tenant, soft delete and access scope (docs/domain-model.md). Without a current tenant, queries return no rows.

- Tenant: Hibernate `@TenantId` with a tenant resolver that reads the current tenant from the session. It applies to every JPA query and to loading by id, and cannot be switched off. The root tenant (all tenants) is allowed only in the sign-in exception below
- Soft delete and access scope: Hibernate filters, enabled for every request with a current tenant

- The scope comes from the role of the current membership: own (owner_id), team (team_id) or all
- Customers without an owner (Enquiry only) pass the scope filter for every member
- Quotes, activities, tasks, meetings and files pass when the user owns them, or may open their lead or project, or their customer when they have neither. Child tables follow their parent
- Filters must also apply when an entity is loaded by id (applyToLoadByKey)
- Native SQL and JdbcClient are not filtered: they must contain the tenant, soft-delete and scope conditions themselves, and need a cross-tenant test
- The tenant condition is never bypassed. The scope or soft-delete filter may be switched off only in the reviewed exceptions below, with the reason in a comment

Reviewed exceptions:
- Sign-in reads the memberships of the user who is signing in, before a tenant is known (root tenant, only in this query)
- Deleting a customer ignores the scope for its leads, projects and linked records, because they can belong to colleagues: open ones block the delete, the rest is deleted with it
- Winning or deleting a lead ignores the scope for its activities, tasks, meetings, quotes and files, because they can belong to colleagues and must follow the lead
- Handing over a customer ignores the scope for its open leads and projects of the old owner, which the new owner may take along
- Deactivating a member ignores the scope for the records they own, which move to the new owner
- Checking whether a lifecycle stage, source, enquiry type, role or team is in use ignores the scope, and the soft-delete filter for references that must stay valid

## Records of one customer
Rules that involve several records of a customer (no open leads or projects when deleting, winning a lead) need the customer row locked first, inside a transaction; read the records after that. Always lock before changing other tables, so that requests cannot deadlock. Winning, closing or deleting a lead also locks the lead, always after the customer. Adding a lead or project to a customer, or an activity, task, meeting, quote or file to a lead, must take the same lock. Taking a quote number locks the tenant_settings row last.

## Logging
Request logs leave out the query string because search terms can be personal information. The production proxies (Caddy, nginx) must do the same. Do not log SQL parameters.

## Before the first production deployment
- Configure forwarded headers for the proxies, so the audit log stores the real IP address
- Add a rate limit per IP address to the login endpoint (it needs the real address)
