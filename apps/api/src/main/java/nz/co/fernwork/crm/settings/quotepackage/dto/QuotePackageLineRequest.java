package nz.co.fernwork.crm.settings.quotepackage.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

/** A service of the price list and its quantity: more than 0, at most 3 decimals. */
public record QuotePackageLineRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID serviceId,

        @Schema(requiredMode = REQUIRED)
        @NotNull
        @DecimalMin(value = "0", inclusive = false)
        @Digits(integer = 9, fraction = 3)
        BigDecimal quantity) {}
