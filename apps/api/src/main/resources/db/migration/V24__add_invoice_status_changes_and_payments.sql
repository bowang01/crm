-- Invoices move through Xero's statuses from the CRM, and payments are recorded in Xero (docs/adr/0009, "Statuses
-- and payments").

ALTER TABLE roles ADD COLUMN can_record_payments boolean NOT NULL DEFAULT false;
UPDATE roles SET can_record_payments = true WHERE is_admin OR can_manage_settings OR can_correct_stage;
COMMENT ON COLUMN roles.can_record_payments IS 'May record payments on invoices, which books them in Xero.';

ALTER TABLE invoices ADD COLUMN paid_at timestamptz;
UPDATE invoices SET paid_at = updated_at WHERE status = 'PAID';
COMMENT ON COLUMN invoices.paid_at IS 'When the CRM saw that the invoice was paid (UTC); null while it is not. The sync follows it for 60 days more, because a payment can be taken back in Xero.';

COMMENT ON COLUMN audit_logs.action IS 'What was done. LOGIN is written when a user enters a tenant; PERMISSION_CHANGE covers role rules, a member''s role and deactivation; CORRECTION is a privacy request to correct a person; IMPORT is a CSV import. Values: LOGIN, EXPORT, DELETE, PERMISSION_CHANGE, PURGE, STAGE_CORRECTION, CORRECTION, IMPORT, CONNECT, DISCONNECT, CHECKLIST_SIGN, CHECKLIST_REOPEN, INVOICE_STATUS, INVOICE_PAYMENT.';
