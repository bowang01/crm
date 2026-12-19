package nz.co.fernwork.crm.activities.meeting;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Which meetings a list shows: those of one record, or those the member holds; planned, done or both; and
 * only those starting from the first time (included) and before the second (excluded), when given.
 */
record MeetingFilter(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,
        Optional<UUID> ownerId,
        Optional<MeetingState> state,
        Optional<Instant> from,
        Optional<Instant> to) {}
