-- Where an invoice is kept and its id there belong together: source and source_invoice_id (docs/adr/0015).
-- Renaming keeps every value; PostgreSQL changes only the catalog.
ALTER TABLE invoices RENAME COLUMN xero_invoice_id TO source_invoice_id;

DROP INDEX ux_invoices_xero_invoice;
CREATE UNIQUE INDEX ux_invoices_source_invoice ON invoices (tenant_id, source, source_invoice_id) WHERE source_invoice_id IS NOT NULL;

COMMENT ON COLUMN invoices.source_invoice_id IS 'The invoice''s id where it is kept, as named by source (Xero''s InvoiceID); set when Xero accepted it. Null for invoices made in the CRM.';
