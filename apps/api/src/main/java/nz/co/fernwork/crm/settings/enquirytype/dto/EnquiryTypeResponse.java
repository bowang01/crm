package nz.co.fernwork.crm.settings.enquirytype.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;
import java.util.UUID;

/**
 * An enquiry type. inUse tells whether it can only be hidden; recordCount (customers, leads and
 * projects) is given only to members who may change the settings.
 */
public record EnquiryTypeResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) boolean active,
        Optional<Boolean> inUse,
        Optional<Long> recordCount,
        @Schema(requiredMode = REQUIRED) int version) {}
