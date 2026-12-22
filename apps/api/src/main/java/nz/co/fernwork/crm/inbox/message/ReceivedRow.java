package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A received message of a conversation; read with JPQL. */
record ReceivedRow(
        UUID id,
        UUID conversationId,
        String subject,
        String body,
        List<String> attachmentNames,
        Instant receivedAt,
        Instant readAt) {}
