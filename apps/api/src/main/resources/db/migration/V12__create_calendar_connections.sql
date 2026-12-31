-- Sprint 14, part 1 (docs/adr/0009-outlook-calendar-and-xero-invoices.md): a member's Outlook connection and
-- the sync state of meetings written to Outlook.

CREATE TABLE calendar_connections (
    id                      uuid PRIMARY KEY,
    tenant_id               uuid NOT NULL REFERENCES tenants (id),
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now(),
    deleted_at              timestamptz,
    created_by_id           uuid,
    version                 integer NOT NULL DEFAULT 0,
    user_id                 uuid NOT NULL,
    provider                varchar(30) NOT NULL,
    account_email           varchar(256),
    refresh_token_encrypted text,
    access_token_encrypted  text,
    access_token_expires_at timestamptz,
    status                  varchar(30) NOT NULL,
    connected_at            timestamptz NOT NULL,
    UNIQUE (tenant_id, id),
    CONSTRAINT ck_calendar_connections_token CHECK (deleted_at IS NOT NULL OR refresh_token_encrypted IS NOT NULL),
    FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE UNIQUE INDEX ux_calendar_connections_user ON calendar_connections (tenant_id, user_id, provider) WHERE deleted_at IS NULL;
CREATE INDEX ix_calendar_connections_created_by_id ON calendar_connections (tenant_id, created_by_id);

COMMENT ON TABLE calendar_connections IS 'A member''s connection to their Microsoft 365 calendar. Only that member can see or use it.';
COMMENT ON COLUMN calendar_connections.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN calendar_connections.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN calendar_connections.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN calendar_connections.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN calendar_connections.deleted_at IS 'Set when the member disconnected; the tokens are cleared then.';
COMMENT ON COLUMN calendar_connections.created_by_id IS 'Member who created the row.';
COMMENT ON COLUMN calendar_connections.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN calendar_connections.user_id IS 'The member whose calendar this is.';
COMMENT ON COLUMN calendar_connections.provider IS 'Calendar service. Values: MICROSOFT.';
COMMENT ON COLUMN calendar_connections.account_email IS 'The Microsoft account that was connected. Personal information.';
COMMENT ON COLUMN calendar_connections.refresh_token_encrypted IS 'Refresh token, AES-GCM encrypted. Null only after a disconnect.';
COMMENT ON COLUMN calendar_connections.access_token_encrypted IS 'Access token, AES-GCM encrypted, kept until shortly before it expires.';
COMMENT ON COLUMN calendar_connections.access_token_expires_at IS 'When the access token stops working (UTC).';
COMMENT ON COLUMN calendar_connections.status IS 'Whether the connection works. Values: ACTIVE, NEEDS_RECONNECT.';
COMMENT ON COLUMN calendar_connections.connected_at IS 'When the member connected (UTC).';

ALTER TABLE meetings ADD COLUMN calendar_user_id uuid;
ALTER TABLE meetings ADD COLUMN calendar_sync_state varchar(30) NOT NULL DEFAULT 'NONE';
ALTER TABLE meetings ADD COLUMN calendar_error varchar(50);
ALTER TABLE meetings ADD COLUMN calendar_attempts integer NOT NULL DEFAULT 0;
ALTER TABLE meetings ADD CONSTRAINT fk_meetings_calendar_user
    FOREIGN KEY (tenant_id, calendar_user_id) REFERENCES tenant_memberships (tenant_id, user_id);
CREATE INDEX ix_meetings_calendar_user_id ON meetings (tenant_id, calendar_user_id);
CREATE INDEX ix_meetings_calendar_pending ON meetings (tenant_id, updated_at)
    WHERE calendar_sync_state IN ('PENDING', 'SYNCING');

COMMENT ON COLUMN meetings.calendar_event_id IS 'Event in the calendar of calendar_user_id (docs/adr/0009).';
COMMENT ON COLUMN meetings.join_url IS 'Teams link made with the Outlook event.';
COMMENT ON COLUMN meetings.calendar_user_id IS 'Member whose Outlook calendar holds the event.';
COMMENT ON COLUMN meetings.calendar_sync_state IS 'State of the Outlook event. Values: NONE, PENDING, SYNCING, SYNCED, FAILED.';
COMMENT ON COLUMN meetings.calendar_error IS 'Code of the last failed write to Outlook, never a message from Microsoft.';
COMMENT ON COLUMN meetings.calendar_attempts IS 'Failed tries of the current change; reset by a success or a retry.';

COMMENT ON COLUMN audit_logs.action IS 'What was done. LOGIN is written when a user enters a tenant; PERMISSION_CHANGE covers role rules, a member''s role and deactivation; CONNECT and DISCONNECT are an outside service linked or unlinked. Values: LOGIN, EXPORT, DELETE, PERMISSION_CHANGE, PURGE, STAGE_CORRECTION, CORRECTION, IMPORT, CONNECT, DISCONNECT.';
