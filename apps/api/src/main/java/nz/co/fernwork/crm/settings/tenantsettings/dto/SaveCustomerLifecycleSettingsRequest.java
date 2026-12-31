package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Both stage ids must be customer statuses of the tenant. */
public record SaveCustomerLifecycleSettingsRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID newCustomerStageId,
        @Schema(requiredMode = REQUIRED) @NotNull UUID wonCustomerStageId,
        @Schema(requiredMode = REQUIRED) boolean showReturnedLabel,
        @Schema(requiredMode = REQUIRED) boolean showResurrectedLabel,
        @Schema(requiredMode = REQUIRED) int version) {}
