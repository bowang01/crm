package nz.co.fernwork.crm.delivery.checklist.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The whole list, saved at once with the version it was based on (0 for a checklist that is not saved yet). */
public record SaveChecklistRequest(
        @Schema(requiredMode = REQUIRED) @NotNull @Size(max = 30)
        List<@Valid ChecklistItemRequest> items,

        @Schema(requiredMode = REQUIRED) int version) {

    public record ChecklistItemRequest(
            @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 200)
            String text,

            @Schema(requiredMode = REQUIRED) boolean done) {}
}
