package nz.co.fernwork.crm.activities.activity.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import nz.co.fernwork.crm.activities.activity.ActivityType;

/** The new type, text and time of an activity, with the version the change is based on. */
public record UpdateActivityRequest(
        @Schema(requiredMode = REQUIRED) @NotNull ActivityType type,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 10000)
        String content,

        @Schema(requiredMode = REQUIRED) @NotNull Instant occurredAt,
        @Schema(requiredMode = REQUIRED) int version) {}
