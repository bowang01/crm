-- Sprint 16, part 1 (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): every email, received or
-- sent, belongs to one conversation with one outside address. Existing mail is moved into conversations: each
-- sent email gets one, a received reply joins the conversation of the message it answers, every other received
-- message gets one of its own, and saved messages become conversations linked to their record.

CREATE TABLE conversations (
    id              uuid NOT NULL,
    tenant_id       uuid NOT NULL,
    mailbox         varchar(30) NOT NULL,
    outside_email   varchar(256) NOT NULL,
    outside_name    varchar(200),
    subject         varchar(500),
    last_message_at timestamptz NOT NULL,
    customer_id     uuid,
    lead_id         uuid,
    project_id      uuid,
    owner_id        uuid,
    team_id         uuid,
    linked_at       timestamptz,
    linked_by_id    uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    deleted_at      timestamptz,
    created_by_id   uuid,
    version         integer NOT NULL DEFAULT 0,
    CONSTRAINT pk_conversations PRIMARY KEY (id),
    CONSTRAINT uq_conversations_tenant_id UNIQUE (tenant_id, id),
    CONSTRAINT ck_conversations_mailbox CHECK (mailbox IN ('SHARED', 'PERSONAL')),
    CONSTRAINT ck_conversations_linked CHECK ((customer_id IS NULL) = (linked_at IS NULL)),
    CONSTRAINT ck_conversations_record CHECK (customer_id IS NOT NULL OR (lead_id IS NULL AND project_id IS NULL))
);

CREATE INDEX ix_conversations_mailbox ON conversations (tenant_id, mailbox, last_message_at DESC);
CREATE INDEX ix_conversations_owner_id ON conversations (tenant_id, owner_id, last_message_at DESC);
CREATE INDEX ix_conversations_outside_email ON conversations (tenant_id, lower(outside_email));
CREATE INDEX ix_conversations_customer_id ON conversations (tenant_id, customer_id);
CREATE INDEX ix_conversations_lead_id ON conversations (tenant_id, lead_id);
CREATE INDEX ix_conversations_project_id ON conversations (tenant_id, project_id);
CREATE INDEX ix_conversations_team_id ON conversations (tenant_id, team_id);
CREATE INDEX ix_conversations_linked_by_id ON conversations (tenant_id, linked_by_id);
CREATE INDEX ix_conversations_created_by_id ON conversations (tenant_id, created_by_id);

COMMENT ON TABLE conversations IS 'One email exchange between the business and one outside address. Unlinked ones are seen by the mailbox rules, linked ones follow their record. Personal information: never logged.';
COMMENT ON COLUMN conversations.id IS 'Primary key (UUIDv7).';
COMMENT ON COLUMN conversations.tenant_id IS 'Tenant that owns the row.';
COMMENT ON COLUMN conversations.mailbox IS 'Where its mail arrives. Values: SHARED (the business''s inbox address and platform addresses), PERSONAL (one member''s connected mailbox, Sprint 17).';
COMMENT ON COLUMN conversations.outside_email IS 'The address on the customer''s side, as received or sent to; compared with lower().';
COMMENT ON COLUMN conversations.outside_name IS 'The name that came with the outside address, if any.';
COMMENT ON COLUMN conversations.subject IS 'Subject of the first message, cut at 500 characters.';
COMMENT ON COLUMN conversations.last_message_at IS 'Time of the newest message, received or sent (UTC); orders the lists.';
COMMENT ON COLUMN conversations.customer_id IS 'The customer it is linked to; null while unlinked.';
COMMENT ON COLUMN conversations.lead_id IS 'The lead it is linked to, if any; moves to the project too when the lead is won.';
COMMENT ON COLUMN conversations.project_id IS 'The project it is linked to, if any.';
COMMENT ON COLUMN conversations.owner_id IS 'Owner of the linked record (lead, else project, else customer); null while unlinked or for an Enquiry only customer.';
COMMENT ON COLUMN conversations.team_id IS 'Team of the owner.';
COMMENT ON COLUMN conversations.linked_at IS 'When it was linked to a record (UTC). Set exactly when customer_id is.';
COMMENT ON COLUMN conversations.linked_by_id IS 'The member who linked it; null when it was linked by sending from the record or by a filed reply.';
COMMENT ON COLUMN conversations.created_at IS 'When the row was created (UTC).';
COMMENT ON COLUMN conversations.updated_at IS 'When the row was last changed (UTC).';
COMMENT ON COLUMN conversations.deleted_at IS 'When the row was soft-deleted (UTC). Null means not deleted.';
COMMENT ON COLUMN conversations.created_by_id IS 'User who created the row. Null: started by mail that arrived with nobody signed in.';
COMMENT ON COLUMN conversations.version IS 'Increased on every change, to detect simultaneous edits.';

ALTER TABLE conversations ADD CONSTRAINT fk_conversations_tenant_id FOREIGN KEY (tenant_id) REFERENCES tenants (id) ON DELETE RESTRICT;
ALTER TABLE conversations ADD CONSTRAINT fk_conversations_customer_id FOREIGN KEY (tenant_id, customer_id) REFERENCES customers (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE conversations ADD CONSTRAINT fk_conversations_lead_id FOREIGN KEY (tenant_id, lead_id) REFERENCES leads (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE conversations ADD CONSTRAINT fk_conversations_project_id FOREIGN KEY (tenant_id, project_id) REFERENCES projects (tenant_id, id) ON DELETE RESTRICT;
ALTER TABLE conversations ADD CONSTRAINT fk_conversations_owner_id FOREIGN KEY (tenant_id, owner_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE conversations ADD CONSTRAINT fk_conversations_linked_by_id FOREIGN KEY (tenant_id, linked_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;
ALTER TABLE conversations ADD CONSTRAINT fk_conversations_created_by_id FOREIGN KEY (tenant_id, created_by_id) REFERENCES tenant_memberships (tenant_id, user_id) ON DELETE RESTRICT;

ALTER TABLE sent_messages ADD COLUMN conversation_id uuid;
ALTER TABLE sent_messages ADD COLUMN internet_message_id varchar(300);
COMMENT ON COLUMN sent_messages.conversation_id IS 'The conversation of an email; null for an SMS.';
COMMENT ON COLUMN sent_messages.internet_message_id IS 'The Message-ID header the CRM sent the email with, so replies that name it join the conversation. Null for SMS and for emails sent before Sprint 16.';

ALTER TABLE inbox_messages ADD COLUMN conversation_id uuid;
ALTER TABLE inbox_messages ADD COLUMN in_reply_to varchar(300);
ALTER TABLE inbox_messages ADD COLUMN reference_ids jsonb NOT NULL DEFAULT '[]'::jsonb;
COMMENT ON COLUMN inbox_messages.conversation_id IS 'The conversation the message belongs to. Set on every row that is not deleted.';
COMMENT ON COLUMN inbox_messages.in_reply_to IS 'The In-Reply-To header, used only to find the conversation.';
COMMENT ON COLUMN inbox_messages.reference_ids IS 'The Message-IDs of the References header (up to 20), used only to find the conversation.';

-- Each sent email starts a conversation linked to its record, owned like the record
UPDATE sent_messages SET conversation_id = gen_random_uuid() WHERE channel = 'EMAIL';

INSERT INTO conversations (id, tenant_id, mailbox, outside_email, subject, last_message_at, customer_id, lead_id,
                           project_id, owner_id, team_id, linked_at, created_at, updated_at, deleted_at, created_by_id)
SELECT s.conversation_id, s.tenant_id, 'SHARED', s.to_address, s.subject, s.created_at, s.customer_id, s.lead_id,
       s.project_id,
       CASE WHEN s.lead_id IS NOT NULL THEN l.owner_id WHEN s.project_id IS NOT NULL THEN p.owner_id ELSE c.owner_id END,
       CASE WHEN s.lead_id IS NOT NULL THEN l.team_id WHEN s.project_id IS NOT NULL THEN p.team_id ELSE c.team_id END,
       s.created_at, s.created_at, s.created_at, s.deleted_at, s.created_by_id
FROM sent_messages s
JOIN customers c ON c.tenant_id = s.tenant_id AND c.id = s.customer_id
LEFT JOIN leads l ON l.tenant_id = s.tenant_id AND l.id = s.lead_id
LEFT JOIN projects p ON p.tenant_id = s.tenant_id AND p.id = s.project_id
WHERE s.channel = 'EMAIL';

-- A reply from the person the message went to joins that message's conversation
UPDATE inbox_messages i SET conversation_id = s.conversation_id
FROM sent_messages s
WHERE s.tenant_id = i.tenant_id AND s.id = i.reply_to_sent_id AND lower(s.to_address) = lower(i.from_email)
  AND i.deleted_at IS NULL AND s.deleted_at IS NULL;

-- Every other received message starts its own; a saved one is linked to the record it was saved to
UPDATE inbox_messages SET conversation_id = gen_random_uuid() WHERE conversation_id IS NULL AND deleted_at IS NULL;

INSERT INTO conversations (id, tenant_id, mailbox, outside_email, outside_name, subject, last_message_at,
                           customer_id, lead_id, project_id, owner_id, team_id, linked_at, linked_by_id, created_at,
                           updated_at)
SELECT i.conversation_id, i.tenant_id, 'SHARED', i.from_email, i.from_name, i.subject, i.received_at, i.customer_id,
       i.lead_id, i.project_id,
       CASE WHEN i.lead_id IS NOT NULL THEN l.owner_id WHEN i.project_id IS NOT NULL THEN p.owner_id ELSE c.owner_id END,
       CASE WHEN i.lead_id IS NOT NULL THEN l.team_id WHEN i.project_id IS NOT NULL THEN p.team_id ELSE c.team_id END,
       i.saved_at, i.saved_by_id, i.received_at, i.received_at
FROM inbox_messages i
LEFT JOIN customers c ON c.tenant_id = i.tenant_id AND c.id = i.customer_id
LEFT JOIN leads l ON l.tenant_id = i.tenant_id AND l.id = i.lead_id
LEFT JOIN projects p ON p.tenant_id = i.tenant_id AND p.id = i.project_id
WHERE i.deleted_at IS NULL
  AND NOT EXISTS (SELECT 1 FROM conversations x WHERE x.id = i.conversation_id);

UPDATE conversations x SET outside_name = (
        SELECT i.from_name FROM inbox_messages i
        WHERE i.conversation_id = x.id AND i.from_name IS NOT NULL AND i.deleted_at IS NULL
        ORDER BY i.received_at LIMIT 1)
WHERE x.outside_name IS NULL;

UPDATE conversations x SET last_message_at = GREATEST(
        x.last_message_at,
        (SELECT max(i.received_at) FROM inbox_messages i WHERE i.conversation_id = x.id AND i.deleted_at IS NULL),
        (SELECT max(s.created_at) FROM sent_messages s WHERE s.conversation_id = x.id AND s.deleted_at IS NULL));

ALTER TABLE sent_messages ADD CONSTRAINT ck_sent_messages_conversation CHECK ((channel = 'EMAIL') = (conversation_id IS NOT NULL));
ALTER TABLE sent_messages ADD CONSTRAINT fk_sent_messages_conversation_id FOREIGN KEY (tenant_id, conversation_id) REFERENCES conversations (tenant_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_sent_messages_conversation_id ON sent_messages (tenant_id, conversation_id, created_at);
CREATE INDEX ix_sent_messages_internet_message_id ON sent_messages (tenant_id, internet_message_id) WHERE internet_message_id IS NOT NULL;

ALTER TABLE inbox_messages ADD CONSTRAINT ck_inbox_messages_conversation CHECK (deleted_at IS NOT NULL OR conversation_id IS NOT NULL);
ALTER TABLE inbox_messages ADD CONSTRAINT fk_inbox_messages_conversation_id FOREIGN KEY (tenant_id, conversation_id) REFERENCES conversations (tenant_id, id) ON DELETE RESTRICT;
CREATE INDEX ix_inbox_messages_conversation_id ON inbox_messages (tenant_id, conversation_id, received_at);
