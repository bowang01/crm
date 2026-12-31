-- Two-way Google Calendar sync (docs/adr/0020): a change read before the CRM's own write is not applied

ALTER TABLE meetings ADD COLUMN calendar_written_at timestamptz;
COMMENT ON COLUMN meetings.calendar_written_at IS 'When the CRM last wrote the event (UTC); a change Google made before it is older than the CRM''s write and is not applied.';

-- Changes read back are matched by the event of a member's calendar
CREATE INDEX ix_meetings_calendar_event ON meetings (tenant_id, calendar_user_id, calendar_event_id)
    WHERE calendar_event_id IS NOT NULL;
