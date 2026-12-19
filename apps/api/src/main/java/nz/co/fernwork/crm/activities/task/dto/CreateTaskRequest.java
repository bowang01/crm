package nz.co.fernwork.crm.activities.task.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * A task on exactly one of a customer, a lead and a project. It is assigned to the member who adds it unless
 * assigneeId names a colleague within the role's "create for" reach.
 */
public record CreateTaskRequest(
        Optional<UUID> customerId,
        Optional<UUID> leadId,
        Optional<UUID> projectId,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 300)
        String title,

        Optional<@Size(max = 5000) String> description,
        Optional<LocalDate> dueDate,
        Optional<Instant> remindAt,
        Optional<UUID> assigneeId) {}
