-- Incremental sync of Xero invoices and recovery from failed syncs (docs/adr/0015).
ALTER TABLE xero_connections
    ADD COLUMN sync_cursor            timestamptz,
    ADD COLUMN last_full_sync_at      timestamptz,
    ADD COLUMN last_sync_succeeded_at timestamptz,
    ADD COLUMN sync_failures          integer NOT NULL DEFAULT 0,
    ADD COLUMN sync_failing_since     timestamptz,
    ADD COLUMN last_sync_error_code   varchar(50),
    ADD COLUMN sync_paused_until      timestamptz,
    ADD COLUMN sync_alerted_at        timestamptz;

COMMENT ON COLUMN xero_connections.sync_cursor IS 'Start of the last sync that succeeded (UTC); the next sync asks Xero for invoices changed since 5 minutes before it. Null: the next sync follows the open invoices by id.';
COMMENT ON COLUMN xero_connections.last_full_sync_at IS 'Start of the last pass by id that covered every open invoice (UTC); one is due once a day.';
COMMENT ON COLUMN xero_connections.last_sync_succeeded_at IS 'Start of the last sync that succeeded (UTC), shown in the settings.';
COMMENT ON COLUMN xero_connections.sync_failures IS 'Failed syncs in a row; set back to 0 by one that succeeds.';
COMMENT ON COLUMN xero_connections.sync_failing_since IS 'When the failed syncs in a row began (UTC); null while syncing works.';
COMMENT ON COLUMN xero_connections.last_sync_error_code IS 'Why the last sync failed. Values: AUTH, RATE_LIMITED, UNAVAILABLE, REJECTED, RECONNECT_NEEDED. Never a message from Xero.';
COMMENT ON COLUMN xero_connections.sync_paused_until IS 'Xero asked the CRM to wait (429 with Retry-After): no sync before this time (UTC).';
COMMENT ON COLUMN xero_connections.sync_alerted_at IS 'When the members who manage settings were told that syncing fails (UTC); cleared by the next sync that succeeds.';

COMMENT ON COLUMN notifications.type IS 'What happened; the UI builds the text from it. Values: TASK_DUE, RECORD_ASSIGNED, MENTION, QUOTE_ACCEPTED, QUOTE_DECLINED, INVOICE_OVERDUE, INVOICE_PAID, REPLY_RECEIVED, REVIEW_RECEIVED, XERO_SYNC_FAILING.';
