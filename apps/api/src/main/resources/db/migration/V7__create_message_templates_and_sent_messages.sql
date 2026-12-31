-- Sprint 12, part 1 (docs/adr/0007-email-sms-and-inbox.md): email and SMS templates, and the emails and SMS a
-- member sends from a record.

CREATE TABLE message_templates (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    channel       varchar(30) NOT NULL,
    name          varchar(100) NOT NULL,
    subject       varchar(300),
    body          text NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_message_templates PRIMARY KEY (id),
    CONSTRAINT uq_message_templates_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_message_templates_name ON message_templates (tenant_id, channel, lower(name)) WHERE deleted_at IS NULL;
CREATE INDEX ix_message_templates_created_by_id ON message_templates (tenant_id, created_by_id);

COMMENT ON TABLE message_templates IS 'Email and SMS texts with words in braces that are filled in for a record when one is chosen.';
COMMENT ON COLUMN message_templates.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN message_templates.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN message_templates.channel IS 'Values: EMAIL, SMS.';
COMMENT ON COLUMN message_templates.name IS 'Unique per tenant and channel, case ignored.';
COMMENT ON COLUMN message_templates.subject IS 'Email only.';
COMMENT ON COLUMN message_templates.body IS 'At most 5000 characters.';
COMMENT ON COLUMN message_templates.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN message_templates.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN message_templates.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN message_templates.created_by_id IS 'User who created the row.';
COMMENT ON COLUMN message_templates.version IS 'Increased on every change, to detect simultaneous edits.';

ALTER TABLE message_templates ADD CONSTRAINT fk_message_templates_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE message_templates ADD CONSTRAINT fk_message_templates_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

CREATE TABLE sent_messages (
    id                  uuid NOT NULL,
    tenant_id           uuid NOT NULL,
    customer_id         uuid NOT NULL,
    lead_id             uuid,
    project_id          uuid,
    owner_id            uuid NOT NULL,
    team_id             uuid,
    channel             varchar(30) NOT NULL,
    to_address          varchar(256) NOT NULL,
    subject             varchar(300),
    body                text NOT NULL,
    quote_id            uuid,
    activity_id         uuid NOT NULL,
    status              varchar(30) NOT NULL DEFAULT 'QUEUED',
    error_code          varchar(60),
    provider_message_id varchar(100),
    reply_token         varchar(40),
    sent_at             timestamptz,
    delivered_at        timestamptz,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    deleted_at          timestamptz,
    created_by_id       uuid,
    version             integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_sent_messages PRIMARY KEY (id),
    CONSTRAINT uq_sent_messages_tenant_id UNIQUE (tenant_id, id)
);

CREATE INDEX ix_sent_messages_customer_id ON sent_messages (tenant_id, customer_id, created_at DESC);
CREATE INDEX ix_sent_messages_lead_id ON sent_messages (tenant_id, lead_id, created_at DESC);
CREATE INDEX ix_sent_messages_project_id ON sent_messages (tenant_id, project_id, created_at DESC);
CREATE INDEX ix_sent_messages_quote_id ON sent_messages (tenant_id, quote_id);
CREATE INDEX ix_sent_messages_activity_id ON sent_messages (tenant_id, activity_id);
CREATE INDEX ix_sent_messages_owner_id ON sent_messages (tenant_id, owner_id);
CREATE INDEX ix_sent_messages_team_id ON sent_messages (tenant_id, team_id);
CREATE INDEX ix_sent_messages_created_by_id ON sent_messages (tenant_id, created_by_id);
CREATE INDEX ix_sent_messages_created_at ON sent_messages (tenant_id, created_at);
CREATE INDEX ix_sent_messages_queued ON sent_messages (tenant_id, status) WHERE status = 'QUEUED';
CREATE INDEX ix_sent_messages_provider_message_id ON sent_messages (provider_message_id) WHERE provider_message_id IS NOT NULL;
CREATE UNIQUE INDEX ux_sent_messages_reply_token ON sent_messages (reply_token) WHERE reply_token IS NOT NULL;

COMMENT ON TABLE sent_messages IS 'An email or SMS a member sent from a customer, lead or project, with its delivery state. Personal information: never logged.';
COMMENT ON COLUMN sent_messages.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN sent_messages.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN sent_messages.customer_id IS 'The customer the message is for.';
COMMENT ON COLUMN sent_messages.lead_id IS 'The lead it was sent from, if any (of the same customer).';
COMMENT ON COLUMN sent_messages.project_id IS 'The project it was sent from, if any (of the same customer).';
COMMENT ON COLUMN sent_messages.owner_id IS 'The member who sent it.';
COMMENT ON COLUMN sent_messages.team_id IS 'The sender''s team in this tenant when it was sent.';
COMMENT ON COLUMN sent_messages.channel IS 'Values: EMAIL, SMS.';
COMMENT ON COLUMN sent_messages.to_address IS 'Email address, or the phone number in international form.';
COMMENT ON COLUMN sent_messages.subject IS 'Email only.';
COMMENT ON COLUMN sent_messages.body IS 'The text as sent.';
COMMENT ON COLUMN sent_messages.quote_id IS 'The quote whose PDF was attached.';
COMMENT ON COLUMN sent_messages.activity_id IS 'The EMAIL or SMS activity made when it was sent.';
COMMENT ON COLUMN sent_messages.status IS 'Values: QUEUED, SENT, DELIVERED, FAILED, BOUNCED.';
COMMENT ON COLUMN sent_messages.error_code IS 'Short code of the failure; never text of the message.';
COMMENT ON COLUMN sent_messages.provider_message_id IS 'The provider''s id for the message; delivery news is matched by it.';
COMMENT ON COLUMN sent_messages.reply_token IS 'Emails only: random lowercase token in the Reply-To address. Unique across tenants.';
COMMENT ON COLUMN sent_messages.sent_at IS 'When the provider accepted it (UTC).';
COMMENT ON COLUMN sent_messages.delivered_at IS 'When it was delivered (UTC).';
COMMENT ON COLUMN sent_messages.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN sent_messages.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN sent_messages.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN sent_messages.created_by_id IS 'User who created the row.';
COMMENT ON COLUMN sent_messages.version IS 'Increased on every change, to detect simultaneous edits.';

ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_quote_id FOREIGN KEY (tenant_id, quote_id) REFERENCES quotes (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_activity_id FOREIGN KEY (tenant_id, activity_id) REFERENCES activities (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
