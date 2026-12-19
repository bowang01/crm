package nz.co.fernwork.crm.sales.project.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** A move to any other status of the tenant. */
public record ChangeProjectStageRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID stageId,
        @Schema(requiredMode = REQUIRED) int version) {}
