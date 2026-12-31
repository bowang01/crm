-- The invoice form follows Xero's own form (docs/adr/0009-outlook-calendar-and-xero-invoices.md, "The form"):
-- the member may change the lines, so an invoice can be more than its quote.

ALTER TABLE invoices ADD COLUMN reference varchar(255);
ALTER TABLE invoices ADD COLUMN branding_theme_id varchar(40);
ALTER TABLE invoices ADD COLUMN tax_mode varchar(30) NOT NULL DEFAULT 'EXCLUSIVE';
ALTER TABLE invoices DROP CONSTRAINT ck_invoices_share;
ALTER TABLE invoices ALTER COLUMN share_percent TYPE numeric(9,2);
ALTER TABLE invoices ADD CONSTRAINT ck_invoices_share CHECK (share_percent >= 0);

COMMENT ON COLUMN invoices.reference IS 'Reference shown on the invoice in Xero.';
COMMENT ON COLUMN invoices.branding_theme_id IS 'Xero''s id of the branding theme; null for the default theme of the organisation.';
COMMENT ON COLUMN invoices.tax_mode IS 'How line amounts relate to GST. Values: EXCLUSIVE, INCLUSIVE, NO_TAX.';
COMMENT ON COLUMN invoices.share_percent IS 'Invoice subtotal as a percentage of the quote subtotal when it was made; above 100 when work was added.';
COMMENT ON COLUMN invoices.lines IS 'The invoice lines sent to Xero (item, description, quantity, unit price, discount, account, tax rate, tracking). Personal information may be in descriptions.';

ALTER TABLE xero_connections ADD COLUMN hidden_invoice_fields varchar(200) NOT NULL DEFAULT '';

COMMENT ON COLUMN xero_connections.hidden_invoice_fields IS 'Fields the business hides on its invoice form, separated by commas. Values: REFERENCE, BRANDING_THEME, ITEM, DISCOUNT, ACCOUNT, TAX_RATE, TAX_AMOUNT, TRACKING.';
