package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A message of the inbox in a conversation, received or written in the business mailbox; read with JPQL. */
record ReceivedRow(
        UUID id,
        UUID conversationId,
        String subject,
        String body,
        List<String> attachmentNames,
        Instant receivedAt,
        Instant readAt,
        MailDirection direction,
        boolean hasHtml) {}
