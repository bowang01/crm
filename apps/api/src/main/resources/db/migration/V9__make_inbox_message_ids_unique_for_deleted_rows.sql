-- Sprint 12 review: a mail that was deleted from the inbox, or that became a pool enquiry, must not come back when the
-- provider delivers it again, so the Message-ID is unique among deleted rows too.

DROP INDEX ux_inbox_messages_message_id;
CREATE UNIQUE INDEX ux_inbox_messages_message_id ON inbox_messages (tenant_id, internet_message_id);
