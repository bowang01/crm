-- A meeting edited while its event is being written waits for that write to finish (docs/adr/0020): a second
-- job taking it meanwhile would make a second event

ALTER TABLE meetings ADD COLUMN calendar_claimed_at timestamptz;
COMMENT ON COLUMN meetings.calendar_claimed_at IS 'When a sync job took the meeting to write its event (UTC); empty when no write is running. Another job does not take it meanwhile, unless the claim is older than ten minutes (the job died).';
