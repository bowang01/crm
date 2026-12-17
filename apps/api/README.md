# apps/api

Java 21 + Spring Boot backend. Structure and rules: docs/architecture.md.

Only the first database migration exists (crm-infrastructure/src/main/resources/db/migration). To create the tables, run in the repo root:
1. docker compose up -d db
2. docker compose run --rm migrate
