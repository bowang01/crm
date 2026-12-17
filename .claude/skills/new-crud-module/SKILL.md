---
name: new-crud-module
description: Add a CRM business module following project conventions (entity, migration, API, frontend list and detail pages, tests)
argument-hint: "[module-name]"
disable-model-invocation: true
allowed-tools:
  - Read
  - Grep
  - Glob
  - Bash(pnpm *)
---

Build full CRUD for the module $ARGUMENTS. Rules live in docs/; this skill only gives the order of work.

1. Read docs/domain-model.md, list the fields and relations for $ARGUMENTS, and wait for my confirmation
2. Backend (apps/api): read docs/architecture.md, docs/api-conventions.md and docs/db-migration.md, then follow an existing module if there is one:
   - Entity and its rules in crm-domain
   - Request and response records, validation and use cases in crm-application
   - Repository, queries and Flyway migration in crm-infrastructure
   - Controller in crm-api: list, get, create, update, soft delete
   - Tests: happy path, validation failure, access denied, cross-tenant access blocked
3. Run the backend checks (commands in AGENTS.md)
4. Regenerate the frontend API client
5. Frontend (apps/web): read docs/frontend-conventions.md, then add the list page and detail/edit page
6. Run pnpm lint && pnpm typecheck && pnpm test
7. When everything passes, summarize the files changed
