package nz.co.fernwork.crm.settings.serviceitem.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * A service of the price list; unitPrice excludes GST. inUse (whether it can only be hidden) and
 * lineCount (lines of standard quotes and quotes) are given only to members who may change the settings.
 */
public record ServiceItemResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        Optional<String> unit,
        @Schema(requiredMode = REQUIRED) BigDecimal unitPrice,
        @Schema(requiredMode = REQUIRED) boolean active,
        Optional<Boolean> inUse,
        Optional<Long> lineCount,
        @Schema(requiredMode = REQUIRED) int version) {}
