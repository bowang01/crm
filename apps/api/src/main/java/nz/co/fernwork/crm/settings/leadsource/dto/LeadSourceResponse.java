package nz.co.fernwork.crm.settings.leadsource.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.leadsource.LeadSourceKind;

/**
 * A lead source. inUse (whether it can only be hidden) and recordCount (customers and leads) are given
 * only to members who may change the settings.
 */
public record LeadSourceResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) LeadSourceKind kind,
        @Schema(requiredMode = REQUIRED) boolean thirdParty,
        @Schema(requiredMode = REQUIRED) boolean active,
        Optional<Boolean> inUse,
        Optional<Long> recordCount,
        @Schema(requiredMode = REQUIRED) int version) {}
