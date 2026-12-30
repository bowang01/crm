package nz.co.fernwork.crm.activities.activity.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.activity.ActivityType;

/**
 * An activity on a record. meetingId is set when it is the result of a meeting. canEdit is true for whoever may change
 * or delete it.
 */
public record ActivityResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) ActivityType type,
        @Schema(requiredMode = REQUIRED) String content,
        @Schema(requiredMode = REQUIRED) Instant occurredAt,
        @Schema(requiredMode = REQUIRED) UUID customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,
        Optional<UUID> meetingId,
        Optional<ActivityWriterResponse> owner,
        @Schema(requiredMode = REQUIRED) boolean canEdit,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) int version) {

    /** Who wrote the activity. */
    public record ActivityWriterResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
