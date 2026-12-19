-- JobRunr runs the background jobs (task reminders, later imports and exports). It creates and updates
-- its own tables when the application starts; they live in the schema "jobs" (jobrunr.database.table-prefix).
-- Flyway only creates the schema, so the tables stay out of the business tables of docs/database-schema.md.

CREATE SCHEMA jobs;

COMMENT ON SCHEMA jobs IS 'Tables of JobRunr (background jobs), created by JobRunr itself.';
