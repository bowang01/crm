-- A business with Xero can choose to make new invoices in the CRM (docs/adr/0014).
ALTER TABLE xero_connections ADD COLUMN new_invoices_in_xero boolean NOT NULL DEFAULT true;
COMMENT ON COLUMN xero_connections.new_invoices_in_xero IS 'Whether new invoices are made in Xero. False: the CRM makes them, while invoices already in Xero are still followed.';
