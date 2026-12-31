package nz.co.fernwork.crm.activities.task;

import java.util.Optional;
import java.util.UUID;

/** Which tasks a list shows: those of one record, or those assigned to the member; open, done or both. */
record TaskFilter(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,
        Optional<UUID> assigneeId,
        Optional<TaskStatus> status) {}
