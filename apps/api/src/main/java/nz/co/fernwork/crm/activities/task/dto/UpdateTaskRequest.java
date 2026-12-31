package nz.co.fernwork.crm.activities.task.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/** The new text, dates and assignee of a task, with the version the change is based on. Left out means none. */
public record UpdateTaskRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 300)
        String title,

        Optional<@Size(max = 5000) String> description,
        Optional<LocalDate> dueDate,
        Optional<Instant> remindAt,
        @Schema(requiredMode = REQUIRED) @NotNull UUID assigneeId,
        @Schema(requiredMode = REQUIRED) int version) {}
