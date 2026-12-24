-- The same form sent twice (a timeout, a double click) makes one invoice.

ALTER TABLE invoices ADD COLUMN request_id uuid;
CREATE UNIQUE INDEX ux_invoices_request_id ON invoices (tenant_id, request_id) WHERE request_id IS NOT NULL;

COMMENT ON COLUMN invoices.request_id IS 'Made up by the form, the same when it is sent again; null for invoices from before the form had one.';
