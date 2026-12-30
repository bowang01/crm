-- Sprint 19 (docs/adr/0018-business-mailbox-imap-rich-email-and-live-inbox.md): one business mailbox per tenant,
-- read over IMAP and sent from over SMTP with an app password; rich text email with templates, signatures and
-- attachments; Google Calendar next to Outlook.

-- The business mailbox
CREATE TABLE mailbox_connections (
    id                 uuid NOT NULL,
    tenant_id          uuid NOT NULL,
    preset             varchar(30) NOT NULL,
    email_address      varchar(256) NOT NULL,
    username           varchar(256) NOT NULL,
    password_encrypted text,
    imap_host          varchar(255) NOT NULL,
    imap_port          integer NOT NULL,
    imap_security      varchar(30) NOT NULL,
    smtp_host          varchar(255) NOT NULL,
    smtp_port          integer NOT NULL,
    smtp_security      varchar(30) NOT NULL,
    sent_folder        varchar(255),
    inbox_uid_validity bigint NOT NULL,
    inbox_last_uid     bigint NOT NULL,
    sent_uid_validity  bigint,
    sent_last_uid      bigint,
    status             varchar(30) NOT NULL,
    last_synced_at     timestamptz,
    last_error         varchar(50),
    connected_by_id    uuid NOT NULL,
    connected_at       timestamptz NOT NULL,
    created_at         timestamptz NOT NULL DEFAULT now(),
    updated_at         timestamptz NOT NULL DEFAULT now(),
    deleted_at         timestamptz,
    created_by_id      uuid,
    version            integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_mailbox_connections PRIMARY KEY (id),
    CONSTRAINT uq_mailbox_connections_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_mailbox_connections_password CHECK (deleted_at IS NOT NULL OR password_encrypted IS NOT NULL),
    CONSTRAINT ck_mailbox_connections_ports CHECK (imap_port BETWEEN 1 AND 65535 AND smtp_port BETWEEN 1 AND 65535)
);

CREATE UNIQUE INDEX ux_mailbox_connections_tenant ON mailbox_connections (tenant_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_mailbox_connections_status ON mailbox_connections (status) WHERE deleted_at IS NULL;
CREATE INDEX ix_mailbox_connections_connected_by_id ON mailbox_connections (tenant_id, connected_by_id);
CREATE INDEX ix_mailbox_connections_created_by_id ON mailbox_connections (tenant_id, created_by_id);

ALTER TABLE mailbox_connections ADD CONSTRAINT fk_mailbox_connections_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE mailbox_connections ADD CONSTRAINT fk_mailbox_connections_connected_by_id FOREIGN KEY (tenant_id, connected_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE mailbox_connections ADD CONSTRAINT fk_mailbox_connections_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

COMMENT ON TABLE mailbox_connections IS 'The business mailbox (info@...), read over IMAP and sent from over SMTP with an app password. One live row per tenant.';
COMMENT ON COLUMN mailbox_connections.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN mailbox_connections.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN mailbox_connections.preset IS 'Which servers were chosen. Values: GMAIL, OTHER.';
COMMENT ON COLUMN mailbox_connections.email_address IS 'The mailbox''s address, used as From; shown in the settings.';
COMMENT ON COLUMN mailbox_connections.username IS 'Username for IMAP and SMTP sign-in; normally the address.';
COMMENT ON COLUMN mailbox_connections.password_encrypted IS 'The app password, AES-256-GCM (shared.crypto.TokenCipher). Null only after a disconnect. Never returned by the API.';
COMMENT ON COLUMN mailbox_connections.imap_host IS 'IMAP server, e.g. imap.gmail.com.';
COMMENT ON COLUMN mailbox_connections.imap_port IS 'IMAP port, e.g. 993.';
COMMENT ON COLUMN mailbox_connections.imap_security IS 'How the IMAP connection is encrypted. Values: TLS, STARTTLS.';
COMMENT ON COLUMN mailbox_connections.smtp_host IS 'SMTP server, e.g. smtp.gmail.com.';
COMMENT ON COLUMN mailbox_connections.smtp_port IS 'SMTP port, e.g. 465.';
COMMENT ON COLUMN mailbox_connections.smtp_security IS 'How the SMTP connection is encrypted. Values: TLS, STARTTLS.';
COMMENT ON COLUMN mailbox_connections.sent_folder IS 'Name of the folder flagged \Sent, found when connecting; null when the server has none.';
COMMENT ON COLUMN mailbox_connections.inbox_uid_validity IS 'UIDVALIDITY of INBOX when it was last read.';
COMMENT ON COLUMN mailbox_connections.inbox_last_uid IS 'Highest UID of INBOX already read; on connecting the highest one then, so no history is imported.';
COMMENT ON COLUMN mailbox_connections.sent_uid_validity IS 'UIDVALIDITY of the Sent folder when it was last read.';
COMMENT ON COLUMN mailbox_connections.sent_last_uid IS 'Highest UID of the Sent folder already read.';
COMMENT ON COLUMN mailbox_connections.status IS 'Values: ACTIVE, NEEDS_RECONNECT (the server refused the password; nothing is read or sent).';
COMMENT ON COLUMN mailbox_connections.last_synced_at IS 'End of the last sync that worked (UTC).';
COMMENT ON COLUMN mailbox_connections.last_error IS 'Code of the last failure, e.g. AUTH_FAILED, HOST_UNREACHABLE, TIMEOUT; never text from the server.';
COMMENT ON COLUMN mailbox_connections.connected_by_id IS 'The member who connected it or last replaced the password.';
COMMENT ON COLUMN mailbox_connections.connected_at IS 'When it was connected (UTC).';
COMMENT ON COLUMN mailbox_connections.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN mailbox_connections.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN mailbox_connections.deleted_at IS 'When the row was soft-deleted (UTC): the mailbox was disconnected. Null means not deleted.';
COMMENT ON COLUMN mailbox_connections.created_by_id IS 'User who created the row.';
COMMENT ON COLUMN mailbox_connections.version IS 'Optimistic locking counter, increased on every change.';

-- Mail read from the business mailbox
ALTER TABLE inbox_messages ADD COLUMN direction varchar(30) NOT NULL DEFAULT 'IN';
ALTER TABLE inbox_messages ADD COLUMN to_email varchar(256);
ALTER TABLE inbox_messages ADD COLUMN mailbox_folder varchar(30);
ALTER TABLE inbox_messages ADD COLUMN mailbox_uid_validity bigint;
ALTER TABLE inbox_messages ADD COLUMN mailbox_uid bigint;
ALTER TABLE inbox_messages ADD COLUMN mailbox_seen_pending boolean NOT NULL DEFAULT false;
ALTER TABLE inbox_messages ADD CONSTRAINT ck_inbox_messages_to_email CHECK ((direction = 'OUT') = (to_email IS NOT NULL));

CREATE INDEX ix_inbox_messages_to_email ON inbox_messages (tenant_id, lower(to_email)) WHERE to_email IS NOT NULL;
CREATE INDEX ix_inbox_messages_seen_pending ON inbox_messages (tenant_id) WHERE mailbox_seen_pending;

COMMENT ON COLUMN inbox_messages.direction IS 'Values: IN (received), OUT (written in the business mailbox outside the CRM, read from its Sent folder; from_email is the mailbox).';
COMMENT ON COLUMN inbox_messages.to_email IS 'For OUT mail the outside address it went to; null for received mail. Personal information.';
COMMENT ON COLUMN inbox_messages.mailbox_folder IS 'Folder of the business mailbox it was read from. Values: INBOX, SENT. Null for mail through Postmark.';
COMMENT ON COLUMN inbox_messages.mailbox_uid_validity IS 'UIDVALIDITY of that folder when it was read; a mismatch means the UID no longer names it.';
COMMENT ON COLUMN inbox_messages.mailbox_uid IS 'IMAP UID of the message in that folder, to mark it read there.';
COMMENT ON COLUMN inbox_messages.mailbox_seen_pending IS 'Opened in the CRM, not yet marked read in the business mailbox.';

-- Sent email: rich text and the way it went
ALTER TABLE sent_messages ADD COLUMN body_html text;
ALTER TABLE sent_messages ADD COLUMN sent_via varchar(30) NOT NULL DEFAULT 'PLATFORM';

COMMENT ON COLUMN sent_messages.body_html IS 'The cleaned HTML of an email as sent; body keeps its plain text part. Null for SMS and older email.';
COMMENT ON COLUMN sent_messages.sent_via IS 'Values: PLATFORM (Postmark, ADR 0007), MAILBOX (SMTP of the business mailbox; no reply token, never DELIVERED).';

-- Email templates are rich text
ALTER TABLE message_templates ADD COLUMN body_html text;

UPDATE message_templates
SET body_html = '<p>' || replace(
        replace(
            replace(replace(replace(replace(body, '&', '&amp;'), '<', '&lt;'), '>', '&gt;'), '"', '&quot;'),
            E'\n\n', '</p><p>'),
        E'\n', '<br>') || '</p>'
WHERE channel = 'EMAIL';

ALTER TABLE message_templates ADD CONSTRAINT ck_message_templates_body_html CHECK ((channel = 'EMAIL') = (body_html IS NOT NULL));

COMMENT ON COLUMN message_templates.body_html IS 'Cleaned HTML of an EMAIL template (at most 100,000 characters); body holds the plain text made from it. Null for SMS.';

-- The source "Convert to lead" starts with
ALTER TABLE tenant_settings ADD COLUMN inbox_lead_source_id uuid;
ALTER TABLE tenant_settings ADD CONSTRAINT fk_tenant_settings_inbox_lead_source_id FOREIGN KEY (tenant_id, inbox_lead_source_id) REFERENCES lead_sources (tenant_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_tenant_settings_inbox_lead_source_id ON tenant_settings (tenant_id, inbox_lead_source_id) WHERE inbox_lead_source_id IS NOT NULL;

UPDATE tenant_settings ts
SET inbox_lead_source_id = (
    SELECT s.id FROM lead_sources s
    WHERE s.tenant_id = ts.tenant_id AND s.kind = 'MANUAL' AND lower(s.name) = 'email' AND s.deleted_at IS NULL
    LIMIT 1);

COMMENT ON COLUMN tenant_settings.inbox_lead_source_id IS 'Lead source (kind MANUAL) that "Convert to lead" in the inbox starts with; null for none.';

-- Google Calendar next to Outlook: one calendar per member, and which calendar holds a meeting's event
DROP INDEX ux_calendar_connections_user;
CREATE UNIQUE INDEX ux_calendar_connections_user ON calendar_connections (tenant_id, user_id) WHERE deleted_at IS NULL;
COMMENT ON COLUMN calendar_connections.provider IS 'Values: MICROSOFT, GOOGLE. A member has one live calendar connection.';

ALTER TABLE meetings ADD COLUMN calendar_provider varchar(30);
UPDATE meetings SET calendar_provider = 'MICROSOFT' WHERE calendar_event_id IS NOT NULL;
ALTER TABLE meetings ADD CONSTRAINT ck_meetings_calendar_provider CHECK ((calendar_event_id IS NULL) OR (calendar_provider IS NOT NULL));
COMMENT ON COLUMN meetings.calendar_provider IS 'Values: MICROSOFT, GOOGLE: whose calendar holds the event. Set when calendar_event_id is.';
COMMENT ON COLUMN meetings.type IS 'Kind of meeting. Values: SITE, TEAMS, MEET (Google Meet), PHONE.';

-- Files uploaded for an email and, once sent, part of it
CREATE TABLE message_attachments (
    id              uuid NOT NULL,
    tenant_id       uuid NOT NULL,
    sent_message_id uuid,
    file_name       varchar(300) NOT NULL,
    content_type    varchar(100) NOT NULL,
    size_bytes      bigint NOT NULL,
    storage_key     varchar(500) NOT NULL,
    owner_id        uuid NOT NULL,
    team_id         uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    deleted_at      timestamptz,
    created_by_id   uuid,
    version         integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_message_attachments PRIMARY KEY (id),
    CONSTRAINT uq_message_attachments_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_message_attachments_size CHECK (size_bytes > 0)
);

CREATE INDEX ix_message_attachments_sent_message_id ON message_attachments (tenant_id, sent_message_id);
CREATE INDEX ix_message_attachments_unsent ON message_attachments (tenant_id, owner_id, created_at) WHERE sent_message_id IS NULL;
CREATE INDEX ix_message_attachments_team_id ON message_attachments (tenant_id, team_id);
CREATE INDEX ix_message_attachments_created_by_id ON message_attachments (tenant_id, created_by_id);

ALTER TABLE message_attachments ADD CONSTRAINT fk_message_attachments_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE message_attachments ADD CONSTRAINT fk_message_attachments_sent_message_id FOREIGN KEY (tenant_id, sent_message_id) REFERENCES sent_messages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE message_attachments ADD CONSTRAINT fk_message_attachments_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE message_attachments ADD CONSTRAINT fk_message_attachments_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

COMMENT ON TABLE message_attachments IS 'A file uploaded for an email and, once sent, part of it. Personal information: follows the message''s customer for export and purge.';
COMMENT ON COLUMN message_attachments.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN message_attachments.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN message_attachments.sent_message_id IS 'The email it was sent with; null until sent (an upload never sent is removed after a day).';
COMMENT ON COLUMN message_attachments.file_name IS 'Name as uploaded; never part of a path.';
COMMENT ON COLUMN message_attachments.content_type IS 'MIME type, from the allowed list of ADR 0005.';
COMMENT ON COLUMN message_attachments.size_bytes IS 'Size in bytes, at most 20 MB; an email''s files together at most 10 MB.';
COMMENT ON COLUMN message_attachments.storage_key IS 'FileStorage key <tenant_id>/<random uuid> (ADR 0005).';
COMMENT ON COLUMN message_attachments.owner_id IS 'The member who uploaded it.';
COMMENT ON COLUMN message_attachments.team_id IS 'Team of the owner.';
COMMENT ON COLUMN message_attachments.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN message_attachments.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN message_attachments.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN message_attachments.created_by_id IS 'User who created the row.';
COMMENT ON COLUMN message_attachments.version IS 'Optimistic locking counter, increased on every change.';

-- A member's email signature in one business
CREATE TABLE email_signatures (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    user_id       uuid NOT NULL,
    body_html     text NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_email_signatures PRIMARY KEY (id),
    CONSTRAINT uq_email_signatures_tenant_id UNIQUE (tenant_id, id)
);

CREATE UNIQUE INDEX ux_email_signatures_user ON email_signatures (tenant_id, user_id) WHERE deleted_at IS NULL;
CREATE INDEX ix_email_signatures_created_by_id ON email_signatures (tenant_id, created_by_id);

ALTER TABLE email_signatures ADD CONSTRAINT fk_email_signatures_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE email_signatures ADD CONSTRAINT fk_email_signatures_user_id FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE email_signatures ADD CONSTRAINT fk_email_signatures_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

COMMENT ON TABLE email_signatures IS 'A member''s email signature in one business; seen and changed only by that member.';
COMMENT ON COLUMN email_signatures.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN email_signatures.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN email_signatures.user_id IS 'The member whose signature it is.';
COMMENT ON COLUMN email_signatures.body_html IS 'Cleaned HTML, at most 20,000 characters; pictures point to /api/v1/me/signature/images/{id}.';
COMMENT ON COLUMN email_signatures.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN email_signatures.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN email_signatures.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN email_signatures.created_by_id IS 'User who created the row.';
COMMENT ON COLUMN email_signatures.version IS 'Optimistic locking counter, increased on every change.';

-- Pictures of a member's signature
CREATE TABLE signature_images (
    id            uuid NOT NULL,
    tenant_id     uuid NOT NULL,
    user_id       uuid NOT NULL,
    content_type  varchar(100) NOT NULL,
    size_bytes    bigint NOT NULL,
    storage_key   varchar(500) NOT NULL,
    created_at    timestamptz NOT NULL DEFAULT now(),
    updated_at    timestamptz NOT NULL DEFAULT now(),
    deleted_at    timestamptz,
    created_by_id uuid,
    version       integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_signature_images PRIMARY KEY (id),
    CONSTRAINT uq_signature_images_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_signature_images_size CHECK (size_bytes > 0 AND size_bytes <= 102400)
);

CREATE INDEX ix_signature_images_user_id ON signature_images (tenant_id, user_id);
CREATE INDEX ix_signature_images_created_by_id ON signature_images (tenant_id, created_by_id);

ALTER TABLE signature_images ADD CONSTRAINT fk_signature_images_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE signature_images ADD CONSTRAINT fk_signature_images_user_id FOREIGN KEY (tenant_id, user_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE signature_images ADD CONSTRAINT fk_signature_images_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

COMMENT ON TABLE signature_images IS 'A picture of a member''s email signature; at most 2 per member, sent inside the email.';
COMMENT ON COLUMN signature_images.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN signature_images.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN signature_images.user_id IS 'The member whose signature it belongs to.';
COMMENT ON COLUMN signature_images.content_type IS 'image/png or image/jpeg.';
COMMENT ON COLUMN signature_images.size_bytes IS 'Size in bytes, at most 100 KB.';
COMMENT ON COLUMN signature_images.storage_key IS 'FileStorage key (ADR 0005).';
COMMENT ON COLUMN signature_images.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN signature_images.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN signature_images.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN signature_images.created_by_id IS 'User who created the row.';
COMMENT ON COLUMN signature_images.version IS 'Optimistic locking counter, increased on every change.';
