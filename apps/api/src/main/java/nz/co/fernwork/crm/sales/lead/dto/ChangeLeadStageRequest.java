package nz.co.fernwork.crm.sales.lead.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;

/** A move to another stage. Lost and Disqualified need a reason. */
public record ChangeLeadStageRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID stageId,
        Optional<@Size(max = 500) String> reason,
        @Schema(requiredMode = REQUIRED) int version) {}
