-- One change of an invoice in Xero at a time, and a payment that is sent again is recognised (docs/adr/0009).
ALTER TABLE invoices
    ADD COLUMN change_started_at timestamptz,
    ADD COLUMN payment_request_id uuid;
COMMENT ON COLUMN invoices.change_started_at IS 'A member''s change is being made in Xero since then (UTC); null when none is. Ignored after three minutes, in case the server stopped meanwhile.';
COMMENT ON COLUMN invoices.payment_request_id IS 'The request id of the last payment sent to Xero, so the same payment sent again after a timeout is recognised.';
