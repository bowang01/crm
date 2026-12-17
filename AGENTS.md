# CRM

> Shared development handbook for every AI agent (Claude Code, Codex, Cursor, etc.).
> Keep only tool-agnostic rules here; Claude-specific notes go in CLAUDE.md.
> Items marked [TBD] are still open.

A multi-tenant SaaS CRM for businesses in New Zealand to manage leads, accounts, contacts, opportunities, activities and tasks.
Each customer business is a tenant; tenants must never see each other's data.
Decisions: docs/adr/ (0001 holds all initial architecture decisions; new decisions start at 0003)

## Which doc to read
Read only the docs that match the task; they are not loaded automatically.

| Task | Read |
| --- | --- |
| Business rules, entities, opportunity stages, access scope | docs/domain-model.md |
| Backend code (layers, controllers, queries) | docs/architecture.md |
| API endpoints, pagination, errors | docs/api-conventions.md |
| Database tables and columns | docs/database-schema.md |
| Database schema changes or migrations | docs/db-migration.md |
| Frontend code | docs/frontend-conventions.md |
| Architecture-level change or "why is it like this?" | docs/adr/ |

## Tech stack
- Frontend: React + TypeScript (apps/web)
  - Vite, React Router, Ant Design, TanStack Query (server data), orval (client and types generated from OpenAPI), Zustand (client-only global state), Vitest + Testing Library
- Backend: Java 21 / Spring Boot 4.2 (apps/api)
  - Maven, Spring MVC, Spring Data JPA / Hibernate (JdbcClient only for complex reports), Flyway, Jakarta Validation, Spring Security with Microsoft and Google sign-in, Spring Session JDBC, springdoc-openapi, Logback, JobRunr (PostgreSQL storage), JUnit + Testcontainers, ArchUnit, Spotless
- Database: PostgreSQL, shared database with TenantId on every business table
- Containers: Docker; docker compose for local dev and production
- Hosting: one Hostinger KVM VPS running Caddy (HTTPS), web (nginx), api and PostgreSQL; CI/CD with GitHub Actions → GHCR → SSH deploy
- UI language: English. All user-facing text goes through react-i18next (keys like t("account.create"), English resource files) so more languages can be added later

## Commands
There is no application code yet, so there are no build, run or test commands. [TBD] with the first code of apps/web and apps/api.

Local environment (repo root):
- Start PostgreSQL (localhost:5433, database crm_dev): docker compose up -d db
- Create or update the tables: docker compose run --rm migrate
- Stop without losing data: docker compose stop

All checks for the side you changed must pass before committing.

## Layout
- apps/web: React frontend, no code yet
  - Planned: src/<feature>, one folder per feature; src/shared, src/i18n, src/app for common code
  - Planned: src/api/generated, the API client generated from the backend OpenAPI spec. Never edit by hand; regenerate instead
- apps/api: Maven project with the modules crm-api, crm-application, crm-domain, crm-infrastructure (details in docs/architecture.md). Only the first Flyway migration in crm-infrastructure exists
  - Planned: openapi/crm-api.json, the OpenAPI spec written by the build. Never edit by hand
- docs/: shared docs (see "Which doc to read"); docs/adr/ holds architecture decision records
- docker-compose.yml: local PostgreSQL and Flyway. The api and web services are added with their code

## Multi-tenancy
- Every business table has a non-null TenantId
- A user can belong to several tenants; role and team are stored per tenant (TenantMembership)
- The current tenant comes only from the server-side session behind the auth cookie. The switch-tenant endpoint is the only one that accepts a TenantId from the client, and it must verify an active membership first
- Hibernate filters apply TenantId on every query; switching a filter off is forbidden outside the reviewed exceptions listed in docs/architecture.md. Native SQL is not filtered and must contain the conditions itself
- Unique indexes include TenantId (e.g. unique email per tenant, not globally)
- Tests for any data access must include a cross-tenant case: tenant A must not read or change tenant B's data

## Code rules
- Background jobs run through JobRunr and always carry the TenantId they work for
- Data for complex reports may use JdbcClient with hand-written SQL, which must still filter by TenantId and scope
- Within a tenant, every query also filters by access scope (OwnerId / TeamId; levels in docs/domain-model.md)
- Money: BigDecimal in Java (never double) and numeric(18,2) in PostgreSQL, with a currency code (default NZD); quotes show amounts excluding and including GST (15%)
- Times: Instant in Java, stored as UTC (timestamptz); each tenant has a time zone (default Pacific/Auckland) used for display and reminders
- Locale defaults: en-NZ, dates shown as dd/MM/yyyy, NZ phone and address formats
- Every business table is soft-deleted (DeletedAt); use a query filter to hide deleted rows. Only the privacy purge physically deletes rows
- Every new endpoint needs request validation and at least one test
- List endpoints must be paginated
- Java: records for requests and responses, constructor injection only, no null returned from methods (use Optional)
- Frontend and backend share contracts only through the OpenAPI spec; do not hand-write duplicate DTO types in the frontend

## Privacy (New Zealand Privacy Act 2020)
- Never write personal information (names, emails, phones, notes) to logs
- Record where each contact's data came from (source field); data collected from a third party may require notifying the person (IPP3A, in force from 1 May 2026)
- Support exporting and correcting all data about one person, and permanently purging it on request
- Security-relevant actions (login, export, delete, permission change) go to an audit log

## Working style
- Always use the Context7 MCP to look up current library docs before writing code that uses a third-party library or API. Do not write library APIs from memory
- State the plan before changing code; for changes touching more than 3 files, propose the approach first
- Run the checks when done; only call it finished when they all pass
- Never commit or push before the user has reviewed the changes and said to commit. When the checks pass, leave the changes uncommitted, summarise what changed and wait. This covers every change (code, tests, docs, config), including small fixes and fixes for a failed CI check; approval of a plan or of an earlier commit does not count

## Branches
- main: released code. Changes arrive only through a pull request from develop
- develop: finished features for the next release
- New work: branch from an up-to-date develop as feature/<name> or fix/<name>, and merge back into develop through a pull request
- Do not commit features directly to main or develop
- Commit, push, open or merge a pull request only after the user's review (see Working style)
- GitHub Actions (.github/workflows/ci.yml) runs on every pull request. It has no real checks until there is code: add them with the first code of each side. main and develop accept only pull requests whose "api" and "web" checks pass

## Never
- Read or modify .env files or application-local.yml / other local secrets
- Hard-code user-facing text in components; use i18n keys
- Modify a migration that has already been committed
- Add a Maven or npm dependency without explaining why first
- Force push
