-- ADR 0019: received mail keeps its HTML and its files, and a reply can go out from a conversation without a record

ALTER TABLE inbox_messages ADD COLUMN body_html text;

COMMENT ON COLUMN inbox_messages.body_html IS 'The mail''s HTML, cleaned at intake (EmailHtml.cleanReceived), shown in a frame without scripts; null when the mail had none or it was too large. Personal information.';
COMMENT ON COLUMN inbox_messages.attachment_names IS 'Names of attachments that were not kept: a type ADR 0005 does not allow, or over the limits of ADR 0019.';

-- Files of received mail (ADR 0019), kept with the rules of ADR 0005; not scanned for viruses
CREATE TABLE inbox_attachments (
    id               uuid NOT NULL,
    tenant_id        uuid NOT NULL,
    inbox_message_id uuid NOT NULL,
    file_name        varchar(300) NOT NULL,
    content_type     varchar(100) NOT NULL,
    size_bytes       bigint NOT NULL,
    storage_key      varchar(500) NOT NULL,
    content_id       varchar(300),
    inline           boolean NOT NULL DEFAULT false,
    created_at       timestamptz NOT NULL DEFAULT now(),
    updated_at       timestamptz NOT NULL DEFAULT now(),
    deleted_at       timestamptz,
    created_by_id    uuid,
    version          integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_inbox_attachments PRIMARY KEY (id),
    CONSTRAINT uq_inbox_attachments_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_inbox_attachments_size CHECK (size_bytes > 0)
);

CREATE INDEX ix_inbox_attachments_inbox_message_id ON inbox_attachments (tenant_id, inbox_message_id);
CREATE INDEX ix_inbox_attachments_created_by_id ON inbox_attachments (tenant_id, created_by_id);

ALTER TABLE inbox_attachments ADD CONSTRAINT fk_inbox_attachments_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE inbox_attachments ADD CONSTRAINT fk_inbox_attachments_inbox_message_id FOREIGN KEY (tenant_id, inbox_message_id) REFERENCES inbox_messages (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE inbox_attachments ADD CONSTRAINT fk_inbox_attachments_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

COMMENT ON TABLE inbox_attachments IS 'A file of a received mail, kept with the type and format checks of ADR 0005 (ADR 0019). Not scanned for viruses: downloaded only, pictures and PDFs previewed. Personal information: follows its message for export and purge.';
COMMENT ON COLUMN inbox_attachments.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN inbox_attachments.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN inbox_attachments.inbox_message_id IS 'The received mail the file came with.';
COMMENT ON COLUMN inbox_attachments.file_name IS 'Name in the mail; never part of a path.';
COMMENT ON COLUMN inbox_attachments.content_type IS 'MIME type, from the allowed list of ADR 0005 (decided by the name and checked against the content).';
COMMENT ON COLUMN inbox_attachments.size_bytes IS 'Size in bytes, at most 20 MB; a mail''s files together at most 25 MB.';
COMMENT ON COLUMN inbox_attachments.storage_key IS 'FileStorage key <tenant_id>/<random uuid> (ADR 0005).';
COMMENT ON COLUMN inbox_attachments.content_id IS 'Content-ID of an inline part, without angle brackets, so cid: pictures of the HTML can point at it; null otherwise.';
COMMENT ON COLUMN inbox_attachments.inline IS 'A picture shown inside the mail rather than attached to it.';
COMMENT ON COLUMN inbox_attachments.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN inbox_attachments.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN inbox_attachments.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN inbox_attachments.created_by_id IS 'User who created the row; null for mail taken in by the system.';
COMMENT ON COLUMN inbox_attachments.version IS 'Optimistic locking counter, increased on every change.';

-- A reply in a conversation without a record has no customer and no activity until the conversation is linked
ALTER TABLE sent_messages ALTER COLUMN customer_id DROP NOT NULL;
ALTER TABLE sent_messages ALTER COLUMN activity_id DROP NOT NULL;
ALTER TABLE sent_messages ADD CONSTRAINT ck_sent_messages_activity_with_customer
    CHECK ((customer_id IS NULL) = (activity_id IS NULL));
ALTER TABLE sent_messages ADD CONSTRAINT ck_sent_messages_unlinked_in_conversation
    CHECK (customer_id IS NOT NULL OR (conversation_id IS NOT NULL AND lead_id IS NULL AND project_id IS NULL));

COMMENT ON COLUMN sent_messages.customer_id IS 'The customer the message is for; null for a reply in a conversation not linked to a record yet (ADR 0019), set when it is linked.';
COMMENT ON COLUMN sent_messages.activity_id IS 'The EMAIL or SMS activity of the message; null while it has no customer (ADR 0019).';
