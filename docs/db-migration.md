# Database change process (Flyway)

1. Change docs/database-schema.md first, then the entity in crm-domain
2. Add an SQL file in apps/api/crm-infrastructure/src/main/resources/db/migration, named V<number>__<description>.sql, e.g. V2__add_lead_rating.sql
3. Every new table and column needs COMMENT ON TABLE / COMMENT ON COLUMN in the same file. The comment of an enum column lists the allowed values, so a new enum value also needs a migration. Add a test that fails when a comment is missing
4. Dropping a column, changing a type or adding a NOT NULL column is a breaking change: write a data migration plan and explain it in the PR
5. Committed migrations are never edited; fix them with a new migration. Flyway refuses to start when an applied file changed
6. Every business table includes the common columns in docs/database-schema.md; indexes and unique constraints start with tenant_id
7. Database naming: snake_case tables and columns
8. Hibernate never changes the schema: spring.jpa.hibernate.ddl-auto is `validate`, so the application does not start when entities and tables differ
9. Apply it to the local database (repo root): docker compose run --rm migrate. Then run the tests: Testcontainers applies all migrations to an empty database
