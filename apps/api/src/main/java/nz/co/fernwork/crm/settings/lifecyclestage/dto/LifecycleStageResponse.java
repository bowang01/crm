package nz.co.fernwork.crm.settings.lifecyclestage.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.lifecyclestage.StageKind;
import nz.co.fernwork.crm.settings.lifecyclestage.StageOutcome;

/**
 * A stage with its fixed outcome (empty for an open stage). inUse (whether it can be deleted) and
 * recordCount (leads, projects or customers at the stage) are given only to members who may change
 * the settings.
 */
public record LifecycleStageResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) StageKind kind,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) String color,
        @Schema(requiredMode = REQUIRED) int position,
        Optional<StageOutcome> outcome,
        @Schema(requiredMode = REQUIRED) boolean needsQuote,
        Optional<Boolean> inUse,
        Optional<Long> recordCount,
        @Schema(requiredMode = REQUIRED) int version) {}
