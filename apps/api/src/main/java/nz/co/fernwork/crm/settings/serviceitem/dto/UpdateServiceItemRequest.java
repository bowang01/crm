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

/** active false hides the service. Quotes already made keep the old name and price. */
public record UpdateServiceItemRequest(
        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 80)
        String name,

        Optional<@Size(max = 20) String> unit,

        @Schema(requiredMode = REQUIRED) @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2)
        BigDecimal unitPrice,

        @Schema(requiredMode = REQUIRED) boolean active,
        @Schema(requiredMode = REQUIRED) int version) {}
