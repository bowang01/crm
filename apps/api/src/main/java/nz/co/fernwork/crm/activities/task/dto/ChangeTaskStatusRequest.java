package nz.co.fernwork.crm.activities.task.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import nz.co.fernwork.crm.activities.task.TaskStatus;

/** Marks a task done, or open again, with the version the change is based on. */
public record ChangeTaskStatusRequest(
        @Schema(requiredMode = REQUIRED) @NotNull TaskStatus status,
        @Schema(requiredMode = REQUIRED) int version) {}
