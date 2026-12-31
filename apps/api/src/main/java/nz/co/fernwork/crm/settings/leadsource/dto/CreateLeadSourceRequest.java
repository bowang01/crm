package nz.co.fernwork.crm.settings.leadsource.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import nz.co.fernwork.crm.settings.leadsource.LeadSourceKind;

/** Only MANUAL for now: WEBSITE and PLATFORM sources feed the pool, which comes in phase 2. */
public record CreateLeadSourceRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 40)
        String name,

        @Schema(requiredMode = REQUIRED) @NotNull LeadSourceKind kind,
        @Schema(requiredMode = REQUIRED) boolean thirdParty) {}
