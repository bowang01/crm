package nz.co.fernwork.crm.activities.meeting;

import java.util.Optional;
import java.util.UUID;

/** Which meetings a list shows: those of one record, or those the member holds; planned, done or both. */
record MeetingFilter(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,
        Optional<UUID> ownerId,
        Optional<MeetingState> state) {}
