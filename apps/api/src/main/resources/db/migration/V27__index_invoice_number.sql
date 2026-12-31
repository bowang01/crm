-- Approving an invoice made in the CRM looks up whether its number was used before, also in Xero (docs/adr/0014).
CREATE INDEX ix_invoices_invoice_number ON invoices (tenant_id, invoice_number) WHERE invoice_number IS NOT NULL;
