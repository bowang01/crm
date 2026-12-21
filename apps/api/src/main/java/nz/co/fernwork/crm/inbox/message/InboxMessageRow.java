package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** An inbox message as the queries select it. Missing values are null. */
record InboxMessageRow(
        UUID id,
        String fromEmail,
        String fromName,
        String subject,
        String body,
        List<String> attachmentNames,
        Instant receivedAt,
        Instant readAt,
        UUID customerId,
        UUID leadId,
        UUID projectId,
        Instant savedAt) {}
