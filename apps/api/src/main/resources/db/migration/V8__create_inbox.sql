-- Sprint 12, part 2 (docs/adr/0007-email-sms-and-inbox.md): the inbox of received mail, the role switch for it,
-- and the random parts of the mail addresses of a business and of a platform source.

ALTER TABLE roles ADD COLUMN can_use_inbox boolean NOT NULL DEFAULT false;
UPDATE roles SET can_use_inbox = can_use_pool;
COMMENT ON COLUMN roles.can_use_inbox IS 'May see and handle the mail that reached the business''s inbox address.';

ALTER TABLE tenant_settings ADD COLUMN inbox_key varchar(40);
UPDATE tenant_settings SET inbox_key = replace(gen_random_uuid()::text, '-', '');
ALTER TABLE tenant_settings ALTER COLUMN inbox_key SET NOT NULL;
CREATE UNIQUE INDEX ux_tenant_settings_inbox_key ON tenant_settings (inbox_key);
COMMENT ON COLUMN tenant_settings.inbox_key IS 'Random lowercase part of the business''s inbox address. Unique across tenants because it is looked up before the tenant is known. It can only add mail to the inbox, so it is stored as it is.';

ALTER TABLE lead_sources ADD COLUMN intake_mail_key varchar(40);
UPDATE lead_sources SET intake_mail_key = replace(gen_random_uuid()::text, '-', '') WHERE kind = 'PLATFORM' AND deleted_at IS NULL;
CREATE UNIQUE INDEX ux_lead_sources_intake_mail_key ON lead_sources (intake_mail_key) WHERE intake_mail_key IS NOT NULL;
COMMENT ON COLUMN lead_sources.intake_mail_key IS 'Random lowercase part of the mail address of a PLATFORM source (null for other kinds). Mail sent to it becomes a pool enquiry. Unique across tenants.';

COMMENT ON COLUMN notifications.type IS 'What happened; the UI builds the text from it. Values: TASK_DUE, RECORD_ASSIGNED, MENTION, QUOTE_ACCEPTED, INVOICE_OVERDUE, REPLY_RECEIVED.';

CREATE TABLE inbox_messages (
    id                  uuid NOT NULL,
    tenant_id           uuid NOT NULL,
    from_email          varchar(256) NOT NULL,
    from_name           varchar(200),
    subject             varchar(500),
    body                text NOT NULL,
    attachment_names    jsonb NOT NULL DEFAULT '[]'::jsonb,
    internet_message_id varchar(300) NOT NULL,
    received_at         timestamptz NOT NULL,
    read_at             timestamptz,
    reply_to_sent_id    uuid,
    customer_id         uuid,
    lead_id             uuid,
    project_id          uuid,
    activity_id         uuid,
    saved_at            timestamptz,
    saved_by_id         uuid,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    deleted_at          timestamptz,
    created_by_id       uuid,
    version             integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_inbox_messages PRIMARY KEY (id),
    CONSTRAINT uq_inbox_messages_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_inbox_messages_saved CHECK ((activity_id IS NULL) = (saved_at IS NULL))
);

CREATE UNIQUE INDEX ux_inbox_messages_message_id ON inbox_messages (tenant_id, internet_message_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_inbox_messages_received_at ON inbox_messages (tenant_id, received_at DESC);
CREATE INDEX ix_inbox_messages_from_email ON inbox_messages (tenant_id, lower(from_email));
CREATE INDEX ix_inbox_messages_unread ON inbox_messages (tenant_id) WHERE read_at IS NULL AND deleted_at IS NULL;
CREATE INDEX ix_inbox_messages_reply_to_sent_id ON inbox_messages (tenant_id, reply_to_sent_id);
CREATE INDEX ix_inbox_messages_customer_id ON inbox_messages (tenant_id, customer_id);
CREATE INDEX ix_inbox_messages_lead_id ON inbox_messages (tenant_id, lead_id);
CREATE INDEX ix_inbox_messages_project_id ON inbox_messages (tenant_id, project_id);
CREATE INDEX ix_inbox_messages_activity_id ON inbox_messages (tenant_id, activity_id);
CREATE INDEX ix_inbox_messages_saved_by_id ON inbox_messages (tenant_id, saved_by_id);
CREATE INDEX ix_inbox_messages_created_by_id ON inbox_messages (tenant_id, created_by_id);

COMMENT ON TABLE inbox_messages IS 'Mail that reached the business''s inbox address. Personal information of people who may not be customers: never logged.';
COMMENT ON COLUMN inbox_messages.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN inbox_messages.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN inbox_messages.from_email IS 'The sender''s address as received; compared with lower().';
COMMENT ON COLUMN inbox_messages.from_name IS 'The sender''s name as received.';
COMMENT ON COLUMN inbox_messages.subject IS 'Subject as received, cut at 500 characters.';
COMMENT ON COLUMN inbox_messages.body IS 'Plain text, at most 50,000 characters; never HTML.';
COMMENT ON COLUMN inbox_messages.attachment_names IS 'Names of attachments that were not kept.';
COMMENT ON COLUMN inbox_messages.internet_message_id IS 'The Message-ID header (or the provider''s id); a repeat is dropped.';
COMMENT ON COLUMN inbox_messages.received_at IS 'When it arrived (UTC).';
COMMENT ON COLUMN inbox_messages.read_at IS 'When somebody opened it first (UTC); shared by all who use the inbox.';
COMMENT ON COLUMN inbox_messages.reply_to_sent_id IS 'The sent message this one answers (found by the token in the address).';
COMMENT ON COLUMN inbox_messages.customer_id IS 'Set when the message is saved to a record, or filed as a reply.';
COMMENT ON COLUMN inbox_messages.lead_id IS 'The lead it was saved to, if any.';
COMMENT ON COLUMN inbox_messages.project_id IS 'The project it was saved to, if any.';
COMMENT ON COLUMN inbox_messages.activity_id IS 'The EMAIL activity made from it. Set exactly when saved_at is.';
COMMENT ON COLUMN inbox_messages.saved_at IS 'When it was saved to a record (UTC).';
COMMENT ON COLUMN inbox_messages.saved_by_id IS 'The member who saved it; null when it was filed as a reply.';
COMMENT ON COLUMN inbox_messages.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN inbox_messages.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN inbox_messages.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN inbox_messages.created_by_id IS 'User who created the row. Null: mail arrives with nobody signed in.';
COMMENT ON COLUMN inbox_messages.version IS 'Increased on every change, to detect simultaneous edits.';

ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_reply_to_sent_id FOREIGN KEY (tenant_id, reply_to_sent_id) REFERENCES sent_messages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_activity_id FOREIGN KEY (tenant_id, activity_id) REFERENCES activities (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_saved_by_id FOREIGN KEY (tenant_id, saved_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
