package nz.co.fernwork.crm.settings.quotepackage.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A standard quote with its lines in order. Amounts are excluding GST, at today's prices. */
public record QuotePackageResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String name,
        @Schema(requiredMode = REQUIRED) List<PackageLine> lines,
        @Schema(requiredMode = REQUIRED) BigDecimal totalExclGst,
        @Schema(requiredMode = REQUIRED) int version) {

    /** serviceActive is false when the service is hidden on the price list. */
    public record PackageLine(
            @Schema(requiredMode = REQUIRED) UUID serviceId,
            @Schema(requiredMode = REQUIRED) String serviceName,
            Optional<String> unit,
            @Schema(requiredMode = REQUIRED) BigDecimal unitPrice,
            @Schema(requiredMode = REQUIRED) boolean serviceActive,
            @Schema(requiredMode = REQUIRED) BigDecimal quantity,
            @Schema(requiredMode = REQUIRED) BigDecimal lineTotal) {}
}
