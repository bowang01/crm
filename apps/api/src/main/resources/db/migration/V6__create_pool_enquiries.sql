-- Sprint 11, the pool (docs/adr/0006-pool-intake.md): the intake key of a website or platform lead source, and
-- the enquiries that arrive through it before a member takes them into a lead.

ALTER TABLE lead_sources ADD COLUMN intake_key varchar(64);

COMMENT ON COLUMN lead_sources.intake_key IS 'Random key in the intake address of a WEBSITE or PLATFORM source (null for MANUAL). Unique across tenants because it is looked up before the tenant is known. It can only add enquiries to the pool, so it is stored as it is.';

CREATE UNIQUE INDEX ux_lead_sources_intake_key ON lead_sources (intake_key) WHERE intake_key IS NOT NULL;

CREATE TABLE pool_enquiries (
    id                    uuid NOT NULL,
    tenant_id             uuid NOT NULL,
    source_id             uuid NOT NULL,
    source_detail         varchar(300),
    enquiry_type_id       uuid,
    name                  varchar(200) NOT NULL,
    company_name          varchar(200),
    phone                 varchar(30),
    email                 varchar(256),
    message               text,
    privacy_notice_status varchar(30) NOT NULL,
    status                varchar(30) NOT NULL DEFAULT 'OPEN',
    lead_id               uuid,
    handled_at            timestamptz,
    handled_by_id         uuid,
    created_at            timestamptz NOT NULL DEFAULT now(),
    updated_at            timestamptz NOT NULL DEFAULT now(),
    deleted_at            timestamptz,
    created_by_id         uuid,
    version               integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_pool_enquiries PRIMARY KEY (id),
    CONSTRAINT uq_pool_enquiries_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_pool_enquiries_contact CHECK (email IS NOT NULL OR phone IS NOT NULL),
    CONSTRAINT ck_pool_enquiries_lead CHECK ((status = 'TAKEN') = (lead_id IS NOT NULL))
);

CREATE INDEX ix_pool_enquiries_status ON pool_enquiries (tenant_id, status, created_at DESC);
CREATE INDEX ix_pool_enquiries_email ON pool_enquiries (tenant_id, lower(email));
CREATE INDEX ix_pool_enquiries_source_id ON pool_enquiries (tenant_id, source_id);
CREATE INDEX ix_pool_enquiries_enquiry_type_id ON pool_enquiries (tenant_id, enquiry_type_id);
CREATE INDEX ix_pool_enquiries_lead_id ON pool_enquiries (tenant_id, lead_id);
CREATE INDEX ix_pool_enquiries_handled_by_id ON pool_enquiries (tenant_id, handled_by_id);
CREATE INDEX ix_pool_enquiries_created_by_id ON pool_enquiries (tenant_id, created_by_id);

COMMENT ON TABLE pool_enquiries IS 'Enquiries that arrived through a website form or platform and that nobody has taken into a lead yet (Privacy Act 2020: personal information of people who may not be customers).';
COMMENT ON COLUMN pool_enquiries.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN pool_enquiries.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN pool_enquiries.source_id IS 'The lead source (WEBSITE or PLATFORM) whose intake address received it.';
COMMENT ON COLUMN pool_enquiries.source_detail IS 'Where it came from within the source, e.g. the page or form.';
COMMENT ON COLUMN pool_enquiries.enquiry_type_id IS 'Set when the sender named one of the tenant''s enquiry types.';
COMMENT ON COLUMN pool_enquiries.name IS 'The person''s name, as sent.';
COMMENT ON COLUMN pool_enquiries.company_name IS 'The person''s company, as sent.';
COMMENT ON COLUMN pool_enquiries.phone IS 'The person''s phone, as sent.';
COMMENT ON COLUMN pool_enquiries.email IS 'The person''s email, as sent.';
COMMENT ON COLUMN pool_enquiries.message IS 'What the person wrote, at most 5000 characters.';
COMMENT ON COLUMN pool_enquiries.privacy_notice_status IS 'Taken from the source when the enquiry arrived (IPP3A). Values: NOT_REQUIRED, PENDING.';
COMMENT ON COLUMN pool_enquiries.status IS 'OPEN enquiries are in the pool. Values: OPEN, TAKEN, DISCARDED.';
COMMENT ON COLUMN pool_enquiries.lead_id IS 'The lead that took it. Set exactly when the status is TAKEN.';
COMMENT ON COLUMN pool_enquiries.handled_at IS 'When it was taken or discarded (UTC).';
COMMENT ON COLUMN pool_enquiries.handled_by_id IS 'The member who took or discarded it.';
COMMENT ON COLUMN pool_enquiries.created_at IS 'When the enquiry was received (UTC).';
COMMENT ON COLUMN pool_enquiries.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN pool_enquiries.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN pool_enquiries.created_by_id IS 'User who created the row. Null: nobody is signed in when a form is sent.';
COMMENT ON COLUMN pool_enquiries.version IS 'Increased on every change, to detect simultaneous edits.';

ALTER TABLE pool_enquiries ADD CONSTRAINT fk_pool_enquiries_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE pool_enquiries ADD CONSTRAINT fk_pool_enquiries_source_id FOREIGN KEY (tenant_id, source_id) REFERENCES lead_sources (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE pool_enquiries ADD CONSTRAINT fk_pool_enquiries_enquiry_type_id FOREIGN KEY (tenant_id, enquiry_type_id) REFERENCES enquiry_types (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE pool_enquiries ADD CONSTRAINT fk_pool_enquiries_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE pool_enquiries ADD CONSTRAINT fk_pool_enquiries_handled_by_id FOREIGN KEY (tenant_id, handled_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE pool_enquiries ADD CONSTRAINT fk_pool_enquiries_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
