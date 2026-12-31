-- Sprint 13, part 1 (docs/adr/0008-campaigns-and-marketing-consent.md): marketing consent of customers with its
-- history, consent sent by the website form, and segments.

ALTER TABLE customers ADD COLUMN email_consent varchar(30);
ALTER TABLE customers ADD COLUMN sms_consent varchar(30);
COMMENT ON COLUMN customers.email_consent IS 'Marketing consent for email. Values: SUBSCRIBED, UNSUBSCRIBED; null means never asked.';
COMMENT ON COLUMN customers.sms_consent IS 'Marketing consent for SMS. Values: SUBSCRIBED, UNSUBSCRIBED; null means never asked.';

ALTER TABLE pool_enquiries ADD COLUMN consent_email boolean NOT NULL DEFAULT false;
ALTER TABLE pool_enquiries ADD COLUMN consent_sms boolean NOT NULL DEFAULT false;
COMMENT ON COLUMN pool_enquiries.consent_email IS 'The website form sent consent to marketing by email.';
COMMENT ON COLUMN pool_enquiries.consent_sms IS 'The website form sent consent to marketing by SMS.';

CREATE TABLE marketing_consent_changes (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    customer_id   uuid NOT NULL,
    channel       varchar(30) NOT NULL,
    consent       varchar(30) NOT NULL,
    origin        varchar(30) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_marketing_consent_changes PRIMARY KEY (id),
    CONSTRAINT uq_marketing_consent_changes_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_marketing_consent_changes_customer_id ON marketing_consent_changes (tenant_id, customer_id, created_at DESC);
CREATE INDEX ix_marketing_consent_changes_created_by_id ON marketing_consent_changes (tenant_id, created_by_id);

COMMENT ON TABLE marketing_consent_changes IS 'Every change of a customer''s marketing consent: the proof of consent. Rows are only added.';
COMMENT ON COLUMN marketing_consent_changes.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN marketing_consent_changes.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN marketing_consent_changes.customer_id IS 'The customer.';
COMMENT ON COLUMN marketing_consent_changes.channel IS 'Values: EMAIL, SMS.';
COMMENT ON COLUMN marketing_consent_changes.consent IS 'Values: SUBSCRIBED, UNSUBSCRIBED.';
COMMENT ON COLUMN marketing_consent_changes.origin IS 'Where it came from. Values: MEMBER, WEBSITE_FORM, UNSUBSCRIBE_LINK, SPAM_COMPLAINT.';
COMMENT ON COLUMN marketing_consent_changes.created_at IS 'When the consent changed (UTC).';
COMMENT ON COLUMN marketing_consent_changes.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN marketing_consent_changes.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN marketing_consent_changes.created_by_id IS 'The member who recorded it; null when nobody was signed in.';
COMMENT ON COLUMN marketing_consent_changes.version IS 'Increased on every change, to detect simultaneous edits.';

ALTER TABLE marketing_consent_changes ADD CONSTRAINT fk_marketing_consent_changes_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE marketing_consent_changes ADD CONSTRAINT fk_marketing_consent_changes_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE marketing_consent_changes ADD CONSTRAINT fk_marketing_consent_changes_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

CREATE TABLE segments (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    name          varchar(100) NOT NULL,
    rule          jsonb NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_segments PRIMARY KEY (id),
    CONSTRAINT uq_segments_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_segments_name ON segments (tenant_id, lower(name)) WHERE deleted_at IS NULL;
CREATE INDEX ix_segments_created_by_id ON segments (tenant_id, created_by_id);

COMMENT ON TABLE segments IS 'Saved rules that pick customers for campaigns.';
COMMENT ON COLUMN segments.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN segments.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN segments.name IS 'Unique per tenant, case ignored.';
COMMENT ON COLUMN segments.rule IS 'The conditions; who matches is worked out when needed.';
COMMENT ON COLUMN segments.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN segments.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN segments.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN segments.created_by_id IS 'User who created the row.';
COMMENT ON COLUMN segments.version IS 'Increased on every change, to detect simultaneous edits.';

ALTER TABLE segments ADD CONSTRAINT fk_segments_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE segments ADD CONSTRAINT fk_segments_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
