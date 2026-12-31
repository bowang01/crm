package nz.co.fernwork.crm.settings.serviceitem.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Optional;

/** unitPrice excludes GST, at most 2 decimals. Leave unit out, or blank, for none. */
public record CreateServiceItemRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 80)
        String name,

        Optional<@Size(max = 20) String> unit,

        @Schema(requiredMode = REQUIRED) @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2)
        BigDecimal unitPrice) {}
