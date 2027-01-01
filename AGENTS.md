# CRM

> Shared development handbook for every AI agent (Claude Code, Codex, Cursor, etc.).
> Keep only tool-agnostic rules here; Claude-specific notes go in CLAUDE.md.
> Items marked [TBD] are still open.

A multi-tenant SaaS CRM for businesses in New Zealand to manage customers, leads with quotes, projects, activities, tasks and meetings. Built for trades and service businesses that quote for a job, win it and then do the work.
Each customer business is a tenant; tenants must never see each other's data.
Decisions: docs/adr/ (0001 architecture and stack; 0002 domain model: customers, leads, projects, tenant settings; 0003 package layout inside a model; 0004 quote PDF; 0005 file storage; 0006 pool intake; 0007 email, SMS and the inbox; 0008 campaigns and marketing consent; 0009 Outlook calendar, Teams links and Xero invoices; 0010 online quote answer, reviews, checklist and sign-off; 0011 conversations and pool assignment (its personal mailboxes replaced by 0018); 0012 optional source and enquiry type; 0013 lead ads from Google Ads and Meta; 0014 invoices made in the CRM without Xero; 0015 Xero webhook, incremental sync and recovery from failed syncs; 0016 production on the shared VPS; 0017 platform admin: opening and suspending businesses; 0018 business mailbox over IMAP, rich email and a live inbox; 0019 full emails, received files and replies without a record; 0020 two-way Google Calendar sync and planning from the home calendar; 0021 file previews (PDF thumbnails) and photo editing; 0022 member invitations; 0023 teams, deactivating members and password reset; 0024 landing page and demo business; new decisions start at 0025)

## Which doc to read

Read only the docs that match the task; they are not loaded automatically.

| Task                                                       | Read                         |
| ---------------------------------------------------------- | ---------------------------- |
| Business rules, entities, lead stages, roles, access scope | docs/domain-model.md         |
| Backend code (layers, controllers, queries)                | docs/architecture.md         |
| API endpoints, pagination, errors                          | docs/api-conventions.md      |
| Database tables and columns                                | docs/database-schema.md      |
| Database schema changes or migrations                      | docs/db-migration.md         |
| Frontend code                                              | docs/frontend-conventions.md |
| Architecture-level change or "why is it like this?"        | docs/adr/                    |

## Tech stack

- Frontend: React + TypeScript (apps/web)
  - Vite, React Router, Mantine (core, hooks, form, dates, notifications, modals, spotlight) with mantine-datatable and lucide-react, TanStack Query (server data), orval (client and types generated from OpenAPI), Zustand (client-only global state), Vitest + Testing Library
- Backend: Java 21 / Spring Boot 4.2 (apps/api)
  - Maven, Spring MVC, Spring Data JPA / Hibernate 7 (JdbcClient only for complex reports), Flyway, Jakarta Validation, Spring Security with Microsoft and Google sign-in, Spring Session JDBC, springdoc-openapi 3, Jackson 3, Spring Boot Actuator (health only), Logback, JobRunr (PostgreSQL storage), JUnit 6 + Testcontainers, ArchUnit, Spotless (palantir-java-format). No Lombok
- Database: PostgreSQL, shared database with tenant_id on every business table
- Containers: Docker; docker compose for local dev and production
- Hosting: one Hostinger KVM VPS shared with other projects; their global-nginx terminates HTTPS and passes crm.bowang.tech to web (nginx), api and PostgreSQL (deploy/docker-compose.prod.yml). Every push to main deploys (GitHub Actions "Deploy" with Hostinger's action, also startable by hand); the VPS builds the images (docs/adr/0016)
- UI language: English. All user-facing text goes through react-i18next (keys like t("customer.create"), English resource files) so more languages can be added later

## Commands

Backend (apps/api):

- Development: ./mvnw test runs the unit tests (about 10 seconds, no Docker needed). The ArchUnit rules and ./mvnw verify are not part of development: CI runs them on every pull request. To check the rules yourself: ./mvnw test -Dtest=ArchitectureTests
- Fix formatting: ./mvnw spotless:apply
- One unit test class: ./mvnw test -Dtest=ProjectTests
- Write openapi/crm-api.json (needs Docker; commit it with the API change): ./mvnw test -Dtests.excluded.groups= -Dtest=OpenApiSpecTest
- ./mvnw verify (what CI runs, about 30 seconds): format, compile, ArchUnit, the unit tests and the few integration tests tagged "integration" (application starts, OpenAPI spec, schema comments) on PostgreSQL via Testcontainers

Frontend (apps/web, pnpm):

- All checks: pnpm lint && pnpm typecheck && pnpm test && pnpm build
- Fix formatting: pnpm format
- After an API change: write the spec in apps/api (the OpenApiSpecTest command above), then pnpm gen:api, and commit both

Local environment (repo root):

- Start PostgreSQL (localhost:5433, database crm_dev): docker compose up -d db
- Create or update the tables: docker compose run --rm migrate
- Start the whole app (localhost:8082; the api runs the migrations on start): docker compose up -d --build
- Backend only (localhost:8081, Swagger UI at /swagger-ui.html): docker compose up -d --build api
- Start the prototype (localhost:8090): docker compose up -d --build prototype. Stop it: docker compose stop prototype
- Stop without losing data: docker compose stop

During development run ./mvnw test for the backend and all checks for the frontend; do not run ./mvnw verify. A small change (a text, label or hint; a few lines in one or two files) needs only what it can break: the typecheck (or a compile) and the test files that cover the changed code. The full checks run once when a feature is done.

## Layout

- apps/web: React frontend (sign-in, choose business, app shell, home, settings, customers)
  - src/<feature>, one folder per feature; src/shared, src/i18n, src/app for common code
  - src/api/generated: the API client generated from the backend OpenAPI spec. Never edit by hand; regenerate instead
- apps/api: one Maven project, root package nz.co.fernwork.crm; packages by business module, then by model, e.g. sales/lead (details in docs/architecture.md). Flyway migrations in src/main/resources/db/migration. So far: sign-in, sessions and tenancy (tenancy), business settings (settings) and customers (sales)
  - openapi/crm-api.json: the OpenAPI spec written by the tests. Never edit by hand
- deploy/: the production compose file, deployed by .github/workflows/deploy.yml (docs/adr/0016)
- prototype/: throwaway clickable prototype with invented data, used to agree on pages and flows (prototype/README.md). Never copy its code into apps/web; its English texts may be reused
- docs/: shared docs (see "Which doc to read"); docs/adr/ holds architecture decision records
- docker-compose.yml: local PostgreSQL, api, web, Flyway and the prototype

## Multi-tenancy

- Every business table has a non-null tenant_id
- A user can belong to several tenants; role and team are stored per tenant (TenantMembership)
- The current tenant comes only from the server-side session behind the auth cookie. The switch-tenant endpoint is the only one that accepts a tenant_id from the client, and it must verify an active membership first
- Hibernate `@TenantId` applies tenant_id to every JPA query and cannot be switched off. Hibernate filters apply access scope and soft delete; switching them off is forbidden outside the reviewed exceptions listed in docs/architecture.md. Native SQL and JdbcClient are not filtered and must contain the conditions themselves
- Unique indexes include tenant_id (e.g. unique email per tenant, not globally)
- Tests: write only unit tests of business logic, on the backend (entity rules, small classes, pure functions) and on the frontend (pure functions, hooks, components with real rules). No integration or endpoint test suites and no exhaustive edge-case sets unless the user asks. The ArchUnit rules and the schema-comment check stay as they are

## Code rules

- Background jobs run through JobRunr and always carry the tenant_id they work for
- Data for complex reports may use JdbcClient with hand-written SQL, which must still filter by tenant_id and scope
- Within a tenant, every query also filters by access scope (owner_id / team_id; levels in docs/domain-model.md)
- Money: BigDecimal in Java (never double) and numeric(18,2) in PostgreSQL, with a currency code (default NZD); quotes show amounts excluding and including GST (15%)
- Times: Instant in Java, stored as UTC (timestamptz); each tenant has a time zone (default Pacific/Auckland) used for display and reminders
- Locale defaults: en-NZ, dates shown as dd/MM/yyyy, NZ phone and address formats
- Every business table is soft-deleted (deleted_at); use a query filter to hide deleted rows. Only the privacy purge physically deletes rows
- Every new endpoint needs request validation
- List endpoints must be paginated
- Java: records for requests and responses, constructor injection only, no null returned from methods (use Optional)
- No Lombok. Entities have no public setters: state changes go through methods that hold the rules (e.g. lead.win())
- No interface + impl pairs for services or repositories; repositories are package-private
- Jackson 3 only (tools.jackson); never import com.fasterxml.jackson, except the annotations in com.fasterxml.jackson.annotation, which Jackson 3 keeps
- Frontend and backend share contracts only through the OpenAPI spec; do not hand-write duplicate DTO types in the frontend

## Privacy (New Zealand Privacy Act 2020)

- Never write personal information (names, emails, phones, notes) to logs
- Record where a customer's or lead's data came from when it is known (optional source field; the law asks for no such field, ADR 0012). Data collected from a third party may require notifying the person (IPP3A, in force from 1 May 2026): a source marked as collected by somebody else makes the record need the privacy notice
- Support exporting and correcting all data about one person, and permanently purging it on request
- Security-relevant actions (login, export, delete, permission change) go to an audit log

## Working style

- Always use the Context7 MCP to look up current library docs before writing code that uses a third-party library or API. Do not write library APIs from memory
- State the plan before changing code; for changes touching more than 3 files, propose the approach first
- Run the checks of Commands when a feature is done (./mvnw test for the backend, all frontend checks); only call it finished when they all pass. For a small change, run only the typecheck and the affected tests (see Commands)
- Never commit or push before the user has reviewed the changes and said to commit. When the checks pass, leave the changes uncommitted, summarise what changed and wait. This covers every change (code, tests, docs, config), including small fixes and fixes for a failed CI check; approval of a plan or of an earlier commit does not count

## Branches

Code flows one way: feature/<name> or fix/<name> → develop → main.

- main: released code, what production runs. Changes arrive only through a pull request from develop, when a release is ready; merging it deploys to production
- develop: long-lived; finished features for the next release. It is never re-created from main
- New work: update develop (git pull), then branch from it as feature/<name> or fix/<name>. Finish one branch and merge it into develop before starting the next; never branch from another unmerged feature branch
- Urgent production fix: branch fix/<name> from main, merge it into main through a pull request, then merge main back into develop
- Merge methods: feature or fix → develop with squash or a merge commit; develop → main always with a merge commit, never squash, so the two branches keep one history
- After merging, delete the branch locally and on GitHub
- Do not commit directly to main or develop
- Commit, push, open or merge a pull request only after the user's review (see Working style)
- GitHub Actions (.github/workflows/ci.yml) runs on every pull request; main and develop accept only pull requests whose "api" and "web" checks pass
- Dependencies are updated by hand: patches and minors as needed (security fixes first), each on its own branch through develop. Major versions are chosen deliberately (stable majors, not the newest)

## Never

- Read or modify .env files or application-local.yml / other local secrets
- Hard-code user-facing text in components; use i18n keys
- Modify a migration that has already been committed
- Add a Maven or npm dependency without explaining why first
- Force push
