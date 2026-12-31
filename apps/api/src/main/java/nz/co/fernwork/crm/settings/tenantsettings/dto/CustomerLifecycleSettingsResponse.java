package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * The customer status of a customer added by hand and of one with a won lead, and which comeback
 * labels the tenant shows. version is the one of the tenant settings row.
 */
public record CustomerLifecycleSettingsResponse(
        @Schema(requiredMode = REQUIRED) UUID newCustomerStageId,
        @Schema(requiredMode = REQUIRED) UUID wonCustomerStageId,
        @Schema(requiredMode = REQUIRED) boolean showReturnedLabel,
        @Schema(requiredMode = REQUIRED) boolean showResurrectedLabel,
        @Schema(requiredMode = REQUIRED) int version) {}
