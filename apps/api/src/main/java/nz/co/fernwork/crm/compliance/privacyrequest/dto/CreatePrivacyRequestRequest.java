package nz.co.fernwork.crm.compliance.privacyrequest.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import nz.co.fernwork.crm.compliance.privacyrequest.PrivacyRequestType;

/** Records that a person asked for something. The deadline is 20 working days from now. */
public record CreatePrivacyRequestRequest(
        @Schema(requiredMode = REQUIRED) @NotNull PrivacyRequestType type,
        @Schema(requiredMode = REQUIRED) @NotNull UUID customerId) {}
