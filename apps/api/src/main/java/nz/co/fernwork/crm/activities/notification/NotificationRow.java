package nz.co.fernwork.crm.activities.notification;

import java.time.Instant;
import java.util.UUID;

/** A notification with the name of its record, as the queries select it. A missing name is null. */
record NotificationRow(
        UUID id,
        NotificationType type,
        NotificationEntityType entityType,
        UUID entityId,
        String recordName,
        Instant readAt,
        Instant createdAt) {}
