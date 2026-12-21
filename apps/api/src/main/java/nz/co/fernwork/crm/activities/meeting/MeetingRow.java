package nz.co.fernwork.crm.activities.meeting;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A meeting with the names of its record and holder, as the queries select it. Missing names are null. */
record MeetingRow(
        UUID id,
        MeetingType type,
        String title,
        Instant startsAt,
        int durationMinutes,
        String place,
        List<String> attendees,
        String note,
        Instant doneAt,
        UUID customerId,
        UUID leadId,
        String leadName,
        UUID projectId,
        String projectName,
        UUID ownerId,
        String ownerName,
        UUID createdById,
        Instant createdAt,
        String joinUrl,
        CalendarSyncState calendarSyncState,
        String calendarError,
        int version) {}
