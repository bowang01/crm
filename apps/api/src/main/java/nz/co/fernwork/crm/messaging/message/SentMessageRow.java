package nz.co.fernwork.crm.messaging.message;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.template.MessageChannel;

/** A sent message as the queries select it. Missing values are null. */
record SentMessageRow(
        UUID id,
        MessageChannel channel,
        String toAddress,
        String subject,
        String body,
        UUID quoteId,
        UUID invoiceId,
        SentMessageStatus status,
        String errorCode,
        UUID ownerId,
        String ownerName,
        Instant sentAt,
        Instant createdAt) {}
