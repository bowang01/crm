-- Spring Session JDBC keeps the server-side sessions behind the crm_session cookie
-- (docs/architecture.md, "Session and tenant"). Its own tables live in the schema "session".
-- Columns as in org/springframework/session/jdbc/schema-postgresql.sql of spring-session-jdbc 4.2.

CREATE SCHEMA session;

CREATE TABLE session.spring_session (
    primary_id            char(36) NOT NULL,
    session_id            char(36) NOT NULL,
    creation_time         bigint NOT NULL,
    last_access_time      bigint NOT NULL,
    max_inactive_interval integer NOT NULL,
    expiry_time           bigint NOT NULL,
    principal_name        varchar(100),
    CONSTRAINT spring_session_pk PRIMARY KEY (primary_id)
);

CREATE UNIQUE INDEX spring_session_ix1 ON session.spring_session (session_id);
CREATE INDEX spring_session_ix2 ON session.spring_session (expiry_time);
CREATE INDEX spring_session_ix3 ON session.spring_session (principal_name);

COMMENT ON TABLE session.spring_session IS 'Server-side sessions of Spring Session. Expired rows are removed by Spring Session.';
COMMENT ON COLUMN session.spring_session.primary_id IS 'Internal key that stays the same when the session id changes.';
COMMENT ON COLUMN session.spring_session.session_id IS 'The session id in the crm_session cookie. Changed at sign-in and when switching tenant.';
COMMENT ON COLUMN session.spring_session.creation_time IS 'When the session started, in milliseconds since 1970 (UTC).';
COMMENT ON COLUMN session.spring_session.last_access_time IS 'Last request of the session, in milliseconds since 1970 (UTC).';
COMMENT ON COLUMN session.spring_session.max_inactive_interval IS 'Seconds without a request after which the session expires.';
COMMENT ON COLUMN session.spring_session.expiry_time IS 'When the session expires, in milliseconds since 1970 (UTC).';
COMMENT ON COLUMN session.spring_session.principal_name IS 'Id of the signed-in user, so all sessions of a user can be ended.';

CREATE TABLE session.spring_session_attributes (
    session_primary_id char(36) NOT NULL,
    attribute_name     varchar(200) NOT NULL,
    attribute_bytes    bytea NOT NULL,
    CONSTRAINT spring_session_attributes_pk PRIMARY KEY (session_primary_id, attribute_name),
    CONSTRAINT spring_session_attributes_fk FOREIGN KEY (session_primary_id)
        REFERENCES session.spring_session (primary_id) ON DELETE CASCADE
);

COMMENT ON TABLE session.spring_session_attributes IS 'Values stored in a session: the security context (user id) and the current tenant id.';
COMMENT ON COLUMN session.spring_session_attributes.session_primary_id IS 'The session (spring_session.primary_id).';
COMMENT ON COLUMN session.spring_session_attributes.attribute_name IS 'Name of the stored value.';
COMMENT ON COLUMN session.spring_session_attributes.attribute_bytes IS 'The value, serialized by Spring Session.';
