package nz.co.fernwork.crm.activities.activity;

import java.time.Instant;
import java.util.UUID;

/** An activity with its writer's name, as the queries select it. */
record ActivityRow(
        UUID id,
        ActivityType type,
        String content,
        Instant occurredAt,
        UUID customerId,
        UUID leadId,
        UUID projectId,
        UUID meetingId,
        UUID ownerId,
        String ownerName,
        Instant createdAt,
        int version) {}
