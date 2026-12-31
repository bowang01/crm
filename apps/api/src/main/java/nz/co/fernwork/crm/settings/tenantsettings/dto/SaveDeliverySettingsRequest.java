package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Up to 30 checklist texts of at most 200 characters. */
public record SaveDeliverySettingsRequest(
        @Schema(requiredMode = REQUIRED) boolean reviewAutoRequest,

        @Schema(requiredMode = REQUIRED) @NotNull @Size(max = 30)
        List<@NotBlank @Size(max = 200) String> defaultChecklistItems,

        @Schema(requiredMode = REQUIRED) int version) {}
