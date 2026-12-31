package nz.co.fernwork.crm.settings.leadsource.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The kind cannot change. active false hides the source. */
public record UpdateLeadSourceRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 40)
        String name,

        @Schema(requiredMode = REQUIRED) boolean thirdParty,
        @Schema(requiredMode = REQUIRED) boolean active,
        @Schema(requiredMode = REQUIRED) int version) {}
