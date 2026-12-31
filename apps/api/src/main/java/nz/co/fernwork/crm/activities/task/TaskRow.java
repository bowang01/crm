package nz.co.fernwork.crm.activities.task;

import java.time.Instant;
import java.util.UUID;

/** A task with the names of its record and people, as the queries select it. Missing names are null. */
record TaskRow(
        UUID id,
        String title,
        String description,
        Instant dueAt,
        Instant remindAt,
        TaskStatus status,
        Instant completedAt,
        UUID customerId,
        UUID leadId,
        String leadName,
        UUID projectId,
        String projectName,
        UUID ownerId,
        String ownerName,
        UUID createdById,
        Instant createdAt,
        int version) {}
