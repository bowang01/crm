# apps/api

Java 21 + Spring Boot 4.2 backend. Structure and rules: docs/architecture.md. Library choices: docs/adr/0001-initial-architecture.md.

## Run (Docker)
In the repo root:
1. docker compose up -d --build api
2. http://localhost:8081/actuator/health shows {"status":"UP"}; Swagger UI at http://localhost:8081/swagger-ui.html

The app itself (http://localhost:8082) reaches the api through the web container at /api/.

The api runs the Flyway migrations (src/main/resources/db/migration) when it starts. The database connection comes from the environment variables DB_URL, DB_USER and DB_PASSWORD, which docker-compose.yml sets for local development.

## Checks
Docker must be running, because the tests start PostgreSQL with Testcontainers.
- ./mvnw verify: format check, compile, ArchUnit rules and tests. It also rewrites openapi/crm-api.json
- ./mvnw spotless:apply: fix formatting

## Profiles
- dev: OpenAPI description and Swagger UI on (docker compose)
- prod: JSON logs (ECS format) to stdout
- test: used by the tests
