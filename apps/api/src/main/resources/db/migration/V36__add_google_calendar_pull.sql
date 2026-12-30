-- Two-way Google Calendar sync (docs/adr/0020): changes made in Google to the CRM's events are read back

ALTER TABLE calendar_connections ADD COLUMN sync_token text;
ALTER TABLE calendar_connections ADD COLUMN pulled_at timestamptz;
COMMENT ON COLUMN calendar_connections.sync_token IS 'Google sync token for reading changes back; null until the first full list and after Google refuses it. Not a credential.';
COMMENT ON COLUMN calendar_connections.pulled_at IS 'When changes were last read back from the calendar (UTC).';

ALTER TABLE meetings ADD COLUMN calendar_event_etag varchar(200);
COMMENT ON COLUMN meetings.calendar_event_etag IS 'Google etag of the event as the CRM last wrote or read it; a change with the same etag is the CRM''s own.';
