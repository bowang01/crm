-- Invoices the business makes in the CRM without Xero (docs/adr/0014).
ALTER TABLE invoices
    ADD COLUMN source varchar(30) NOT NULL DEFAULT 'XERO',
    ADD COLUMN issuer jsonb,
    ADD COLUMN issued_at timestamptz,
    ALTER COLUMN customer_id DROP NOT NULL,
    ALTER COLUMN project_id DROP NOT NULL,
    ALTER COLUMN quote_id DROP NOT NULL,
    ADD CONSTRAINT ck_invoices_links CHECK (source = 'CRM' OR (customer_id IS NOT NULL AND project_id IS NOT NULL AND quote_id IS NOT NULL)),
    ADD CONSTRAINT ck_invoices_issued CHECK (source <> 'CRM' OR status NOT IN ('AUTHORISED', 'PAID', 'VOIDED') OR (invoice_number IS NOT NULL AND issuer IS NOT NULL));
CREATE UNIQUE INDEX ux_invoices_own_number ON invoices (tenant_id, invoice_number) WHERE source = 'CRM' AND invoice_number IS NOT NULL;

COMMENT ON TABLE invoices IS 'Invoices made from a project, in Xero or in the CRM itself (source). For those in Xero, Xero is the source of truth for status, number, due date and amounts; one made in the CRM is the only original, so an issued one is never deleted.';
COMMENT ON COLUMN invoices.source IS 'Where the invoice is kept. Values: XERO, CRM.';
COMMENT ON COLUMN invoices.issuer IS 'The business as printed on an invoice made in the CRM (name, GST number, address, bank account, note), copied when it was approved. Null for drafts and for invoices in Xero.';
COMMENT ON COLUMN invoices.issued_at IS 'When an invoice made in the CRM was approved and got its number (UTC).';
COMMENT ON COLUMN invoices.invoice_number IS 'Number given by Xero, or taken from the business''s own numbering when an invoice made in the CRM is approved.';
COMMENT ON COLUMN invoices.customer_id IS 'Customer the invoice is for. Null only after the privacy purge of the customer, which keeps issued invoices made in the CRM.';
COMMENT ON COLUMN invoices.project_id IS 'Project the invoice was made from; access follows the project. Null only after the privacy purge of its customer.';
COMMENT ON COLUMN invoices.quote_id IS 'Quote the invoice was made from. Null only after the privacy purge of its customer.';

CREATE TABLE invoice_payments (
    id            uuid PRIMARY KEY,
    tenant_id     uuid NOT NULL REFERENCES tenants (id),
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    invoice_id    uuid NOT NULL,
    request_id    uuid NOT NULL,
    paid_on       date NOT NULL,
    amount        numeric(18,2) NOT NULL,
    reference     varchar(255),
    UNIQUE (tenant_id, id),
    UNIQUE (tenant_id, request_id),
    CONSTRAINT ck_invoice_payments_amount CHECK (amount > 0),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, invoice_id) REFERENCES invoices (tenant_id, id)
);
CREATE INDEX ix_invoice_payments_invoice_id ON invoice_payments (tenant_id, invoice_id);
CREATE INDEX ix_invoice_payments_created_by_id ON invoice_payments (tenant_id, created_by_id);

COMMENT ON TABLE invoice_payments IS 'Payments on invoices made in the CRM. Payments on invoices in Xero are kept there.';
COMMENT ON COLUMN invoice_payments.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN invoice_payments.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN invoice_payments.created_at IS 'When the payment was recorded (UTC).';
COMMENT ON COLUMN invoice_payments.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN invoice_payments.deleted_at IS 'Set when a payment recorded by mistake was removed.';
COMMENT ON COLUMN invoice_payments.created_by_id IS 'Member who recorded the payment.';
COMMENT ON COLUMN invoice_payments.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN invoice_payments.invoice_id IS 'Invoice that was paid.';
COMMENT ON COLUMN invoice_payments.request_id IS 'Made up by the form, the same when it is sent again, so a payment is recorded once.';
COMMENT ON COLUMN invoice_payments.paid_on IS 'Day the money came in, in the business''s time zone.';
COMMENT ON COLUMN invoice_payments.amount IS 'Amount paid, including GST, in the business''s currency.';
COMMENT ON COLUMN invoice_payments.reference IS 'What the member noted, such as the bank reference.';

ALTER TABLE sent_messages ADD COLUMN invoice_id uuid;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_invoice_id FOREIGN KEY (tenant_id, invoice_id) REFERENCES invoices (tenant_id, id);
CREATE INDEX ix_sent_messages_invoice_id ON sent_messages (tenant_id, invoice_id);
COMMENT ON COLUMN sent_messages.invoice_id IS 'Invoice made in the CRM that is attached to the email as a PDF.';

COMMENT ON COLUMN audit_logs.action IS 'What was done. LOGIN is written when a user enters a tenant; PERMISSION_CHANGE covers role rules, a member''s role and deactivation; CORRECTION is a privacy request to correct a person; IMPORT is a CSV import. Values: LOGIN, EXPORT, DELETE, PERMISSION_CHANGE, PURGE, STAGE_CORRECTION, CORRECTION, IMPORT, CONNECT, DISCONNECT, CHECKLIST_SIGN, CHECKLIST_REOPEN, INVOICE_STATUS, INVOICE_PAYMENT, INVOICE_PAYMENT_REMOVED.';
