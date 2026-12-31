package nz.co.fernwork.crm.settings.enquirytype.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** active false hides the type. */
public record UpdateEnquiryTypeRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 40)
        String name,

        @Schema(requiredMode = REQUIRED) boolean active,
        @Schema(requiredMode = REQUIRED) int version) {}
