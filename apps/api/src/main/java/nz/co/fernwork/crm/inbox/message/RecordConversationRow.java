package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.UUID;

/** A conversation linked to a record, as RecordConversationQueries selects it. */
record RecordConversationRow(UUID id, String subject, String outsideEmail, Instant lastMessageAt) {}
