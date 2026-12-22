package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Whether customers are asked for a review when a project is completed, and the checks a project checklist starts
 * from. version is the one of the tenant settings row.
 */
public record DeliverySettingsResponse(
        @Schema(requiredMode = REQUIRED) boolean reviewAutoRequest,
        @Schema(requiredMode = REQUIRED) List<String> defaultChecklistItems,
        @Schema(requiredMode = REQUIRED) int version) {}
