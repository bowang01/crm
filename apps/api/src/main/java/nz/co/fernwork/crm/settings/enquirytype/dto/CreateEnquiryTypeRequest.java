package nz.co.fernwork.crm.settings.enquirytype.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateEnquiryTypeRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 40)
        String name) {}
