package nz.co.fernwork.crm.settings.lifecyclestage.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * All stages of one kind, in the order they should have, and the open stages to delete. New stages
 * have no id. Fixed stages always stay after the open ones and only their colour is taken. Every
 * existing open stage must be listed or deleted: one that is neither was added by somebody else since
 * the list was read, so the save is refused with CONCURRENCY_CONFLICT.
 */
public record SaveLifecycleStagesRequest(
        @Schema(requiredMode = REQUIRED) @NotNull @Size(min = 1, max = 30)
        List<@NotNull @Valid Stage> stages,

        @Schema(requiredMode = REQUIRED) @NotNull @Size(max = 30)
        List<@NotNull @Valid DeletedStage> deleted) {

    /** The colours of the theme a stage can have. */
    public static final String COLORS = "gray|cyan|blue|green|yellow|orange|red|grape";

    /** One stage. version is the one it was read with; it is ignored for a new stage. */
    public record Stage(
            Optional<UUID> id,

            @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 30)
            String name,

            @Schema(
                    requiredMode = REQUIRED,
                    allowableValues = {"gray", "cyan", "blue", "green", "yellow", "orange", "red", "grape"})
            @NotNull
            @Pattern(regexp = COLORS)
            String color,

            @Schema(requiredMode = REQUIRED) boolean needsQuote,
            @Schema(requiredMode = REQUIRED) int version) {}

    /** An open stage to delete, with the version it was read with. */
    public record DeletedStage(
            @Schema(requiredMode = REQUIRED) @NotNull UUID id,
            @Schema(requiredMode = REQUIRED) int version) {}
}
