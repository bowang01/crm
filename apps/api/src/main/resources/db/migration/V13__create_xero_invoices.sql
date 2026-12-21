-- Sprint 14, part 2 (docs/adr/0009-outlook-calendar-and-xero-invoices.md): the Xero connection of a business,
-- the Xero contact of a customer, and the invoices made from projects.

ALTER TABLE roles ADD COLUMN can_create_invoices boolean NOT NULL DEFAULT false;
UPDATE roles SET can_create_invoices = true WHERE is_admin OR can_manage_settings OR can_correct_stage;
COMMENT ON COLUMN roles.can_create_invoices IS 'May make invoices in Xero from a project.';

CREATE TABLE xero_connections (
    id                      uuid PRIMARY KEY,
    tenant_id               uuid NOT NULL REFERENCES tenants (id),
    created_at              timestamptz NOT NULL DEFAULT now(),
    updated_at              timestamptz NOT NULL DEFAULT now(),
    deleted_at              timestamptz,
    created_by_id           uuid,
    version                 integer NOT NULL DEFAULT 0,
    xero_tenant_id          varchar(40) NOT NULL,
    organisation_name       varchar(200),
    refresh_token_encrypted text,
    access_token_encrypted  text,
    access_token_expires_at timestamptz,
    status                  varchar(30) NOT NULL,
    sales_account_code      varchar(10) NOT NULL DEFAULT '200',
    connected_at            timestamptz NOT NULL,
    connected_by_id         uuid NOT NULL,
    UNIQUE (tenant_id, id),
    CONSTRAINT ck_xero_connections_token CHECK (deleted_at IS NOT NULL OR refresh_token_encrypted IS NOT NULL),
    FOREIGN KEY (tenant_id, connected_by_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE UNIQUE INDEX ux_xero_connections_tenant ON xero_connections (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_xero_connections_connected_by_id ON xero_connections (tenant_id, connected_by_id);
CREATE INDEX ix_xero_connections_created_by_id ON xero_connections (tenant_id, created_by_id);

COMMENT ON TABLE xero_connections IS 'The Xero organisation a business connected; at most one live row per business.';
COMMENT ON COLUMN xero_connections.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN xero_connections.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN xero_connections.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN xero_connections.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN xero_connections.deleted_at IS 'Set when the business disconnected; the tokens are cleared then.';
COMMENT ON COLUMN xero_connections.created_by_id IS 'Member who created the row.';
COMMENT ON COLUMN xero_connections.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN xero_connections.xero_tenant_id IS 'The Xero organisation id, sent as Xero-tenant-id.';
COMMENT ON COLUMN xero_connections.organisation_name IS 'Name of the Xero organisation, shown in the settings.';
COMMENT ON COLUMN xero_connections.refresh_token_encrypted IS 'Refresh token, AES-GCM encrypted. Replaced on every use. Null only after a disconnect.';
COMMENT ON COLUMN xero_connections.access_token_encrypted IS 'Access token, AES-GCM encrypted, kept until shortly before it expires.';
COMMENT ON COLUMN xero_connections.access_token_expires_at IS 'When the access token stops working (UTC).';
COMMENT ON COLUMN xero_connections.status IS 'Whether the connection works. Values: ACTIVE, NEEDS_RECONNECT.';
COMMENT ON COLUMN xero_connections.sales_account_code IS 'Xero account code that invoice lines are booked to.';
COMMENT ON COLUMN xero_connections.connected_at IS 'When the connection was made (UTC).';
COMMENT ON COLUMN xero_connections.connected_by_id IS 'Member who connected Xero.';

CREATE TABLE xero_contacts (
    id              uuid PRIMARY KEY,
    tenant_id       uuid NOT NULL REFERENCES tenants (id),
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    deleted_at      timestamptz,
    created_by_id   uuid,
    version         integer NOT NULL DEFAULT 0,
    customer_id     uuid NOT NULL,
    xero_tenant_id  varchar(40) NOT NULL,
    xero_contact_id varchar(40) NOT NULL,
    UNIQUE (tenant_id, id),
    FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id)
);

CREATE UNIQUE INDEX ux_xero_contacts_customer ON xero_contacts (tenant_id, customer_id, xero_tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_xero_contacts_created_by_id ON xero_contacts (tenant_id, created_by_id);

COMMENT ON TABLE xero_contacts IS 'Which Xero contact stands for which customer.';
COMMENT ON COLUMN xero_contacts.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN xero_contacts.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN xero_contacts.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN xero_contacts.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN xero_contacts.deleted_at IS 'Set when the row is hidden.';
COMMENT ON COLUMN xero_contacts.created_by_id IS 'Member who created the row; null when a background job did.';
COMMENT ON COLUMN xero_contacts.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN xero_contacts.customer_id IS 'The customer.';
COMMENT ON COLUMN xero_contacts.xero_tenant_id IS 'The Xero organisation the contact is in.';
COMMENT ON COLUMN xero_contacts.xero_contact_id IS 'Xero''s id of the contact.';

CREATE TABLE invoices (
    id                  uuid PRIMARY KEY,
    tenant_id           uuid NOT NULL REFERENCES tenants (id),
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    deleted_at          timestamptz,
    created_by_id       uuid,
    version             integer NOT NULL DEFAULT 0,
    owner_id            uuid NOT NULL,
    team_id             uuid,
    customer_id         uuid NOT NULL,
    project_id          uuid NOT NULL,
    quote_id            uuid NOT NULL,
    share_percent       numeric(5,2) NOT NULL,
    status              varchar(30) NOT NULL,
    xero_invoice_id     varchar(40),
    invoice_number      varchar(50),
    issue_date          date NOT NULL,
    due_date            date NOT NULL,
    gst_rate            numeric(5,4) NOT NULL,
    subtotal_excl_gst   numeric(18,2) NOT NULL,
    gst_amount          numeric(18,2) NOT NULL,
    total_incl_gst      numeric(18,2) NOT NULL,
    amount_due          numeric(18,2) NOT NULL,
    amount_paid         numeric(18,2) NOT NULL DEFAULT 0,
    lines               jsonb NOT NULL,
    contact             jsonb NOT NULL,
    error_code          varchar(50),
    last_synced_at      timestamptz,
    overdue_notified_at timestamptz,
    UNIQUE (tenant_id, id),
    CONSTRAINT ck_invoices_share CHECK (share_percent > 0 AND share_percent <= 100),
    FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, team_id) REFERENCES teams (tenant_id, id),
    FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id),
    FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id),
    FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id),
    FOREIGN KEY (tenant_id, quote_id) REFERENCES quotes (tenant_id, id)
);

CREATE UNIQUE INDEX ux_invoices_xero_invoice ON invoices (tenant_id, xero_invoice_id) WHERE xero_invoice_id IS NOT NULL;
CREATE INDEX ix_invoices_project_id ON invoices (tenant_id, project_id);
CREATE INDEX ix_invoices_customer_id ON invoices (tenant_id, customer_id);
CREATE INDEX ix_invoices_quote_id ON invoices (tenant_id, quote_id);
CREATE INDEX ix_invoices_owner_id ON invoices (tenant_id, owner_id);
CREATE INDEX ix_invoices_team_id ON invoices (tenant_id, team_id);
CREATE INDEX ix_invoices_created_by_id ON invoices (tenant_id, created_by_id);
CREATE INDEX ix_invoices_open ON invoices (tenant_id, status) WHERE status IN ('CREATING', 'DRAFT', 'SUBMITTED', 'AUTHORISED');

COMMENT ON TABLE invoices IS 'Invoices made in Xero from a project. After the first sync Xero is the source of truth for status, number, due date and amounts.';
COMMENT ON COLUMN invoices.id IS 'Primary key (UUIDv7); also the idempotency key of the create call to Xero.';
COMMENT ON COLUMN invoices.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN invoices.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN invoices.updated_at IS 'When the row last changed (UTC).';
COMMENT ON COLUMN invoices.deleted_at IS 'Set when the row is hidden.';
COMMENT ON COLUMN invoices.created_by_id IS 'Member who made the invoice.';
COMMENT ON COLUMN invoices.version IS 'Optimistic locking counter.';
COMMENT ON COLUMN invoices.owner_id IS 'Owner of the project when the invoice was made; the member told when it is overdue.';
COMMENT ON COLUMN invoices.team_id IS 'The owner''s team at that time.';
COMMENT ON COLUMN invoices.customer_id IS 'Customer the invoice is for.';
COMMENT ON COLUMN invoices.project_id IS 'Project the invoice was made from; access follows the project.';
COMMENT ON COLUMN invoices.quote_id IS 'Quote the invoice was made from.';
COMMENT ON COLUMN invoices.share_percent IS 'Share of the quote invoiced, 0.01 to 100.';
COMMENT ON COLUMN invoices.status IS 'Values: CREATING, FAILED, DRAFT, SUBMITTED, AUTHORISED, PAID, VOIDED, DELETED (the last five are Xero''s words).';
COMMENT ON COLUMN invoices.xero_invoice_id IS 'Xero''s id of the invoice, set when Xero accepted it.';
COMMENT ON COLUMN invoices.invoice_number IS 'Number given by Xero.';
COMMENT ON COLUMN invoices.issue_date IS 'Invoice date.';
COMMENT ON COLUMN invoices.due_date IS 'Due date; copied from Xero on every sync.';
COMMENT ON COLUMN invoices.gst_rate IS 'GST rate of the quote.';
COMMENT ON COLUMN invoices.subtotal_excl_gst IS 'Amount excluding GST; the CRM''s calculation until Xero''s is copied.';
COMMENT ON COLUMN invoices.gst_amount IS 'GST amount.';
COMMENT ON COLUMN invoices.total_incl_gst IS 'Amount including GST.';
COMMENT ON COLUMN invoices.amount_due IS 'What is still unpaid, including GST.';
COMMENT ON COLUMN invoices.amount_paid IS 'What was paid, including GST.';
COMMENT ON COLUMN invoices.lines IS 'The invoice lines sent to Xero (description, quantity, unit price). Personal information may be in descriptions.';
COMMENT ON COLUMN invoices.contact IS 'Name, email and phone of the customer when the invoice was made, for creating the Xero contact. Personal information.';
COMMENT ON COLUMN invoices.error_code IS 'Code of the failure, never a message from Xero.';
COMMENT ON COLUMN invoices.last_synced_at IS 'When Xero was last asked about the invoice (UTC).';
COMMENT ON COLUMN invoices.overdue_notified_at IS 'When the overdue notice was sent; cleared when the due date moves to a day that is not overdue.';
