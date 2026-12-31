package nz.co.fernwork.crm.compliance.privacyrequest.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Why the request is declined. Do not write personal information into it. */
public record DeclinePrivacyRequestRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 1000)
        String note) {}
