package nz.co.fernwork.crm.activities.task.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.task.TaskGroup;
import nz.co.fernwork.crm.activities.task.TaskStatus;

/**
 * A task. The due date is a day in the tenant's time zone; group says where an open task sits on My tasks.
 * canEdit is true for whoever may change, reassign or delete it (anybody who may open its record can mark
 * it done). The lead or project name is missing when the member may not open it.
 */
public record TaskResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String title,
        Optional<String> description,
        Optional<LocalDate> dueDate,
        Optional<Instant> remindAt,
        @Schema(requiredMode = REQUIRED) TaskStatus status,
        Optional<Instant> completedAt,
        Optional<TaskGroup> group,
        @Schema(requiredMode = REQUIRED) UUID customerId,
        Optional<String> customerName,
        Optional<TaskRecordResponse> lead,
        Optional<TaskRecordResponse> project,
        Optional<TaskPersonResponse> assignee,
        @Schema(requiredMode = REQUIRED) boolean canEdit,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) int version) {

    /** The lead or project of a task. */
    public record TaskRecordResponse(
            @Schema(requiredMode = REQUIRED) UUID id, Optional<String> name) {}

    /** Who a task is assigned to. */
    public record TaskPersonResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
