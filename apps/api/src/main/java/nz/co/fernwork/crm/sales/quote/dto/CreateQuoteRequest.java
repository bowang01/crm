package nz.co.fernwork.crm.sales.quote.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A quote for an open lead, sent as it is: it cannot be changed afterwards. Lines from the price list name
 * their service; description and price may differ from it. Prices exclude GST.
 */
public record CreateQuoteRequest(
        @Schema(requiredMode = REQUIRED) @NotNull UUID leadId,

        @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 300)
        String title,

        @Schema(requiredMode = REQUIRED) @NotNull LocalDate validUntil,
        Optional<@Size(max = 5000) String> note,

        @Schema(requiredMode = REQUIRED) @NotNull @Size(min = 1, max = 100)
        List<@Valid @NotNull QuoteLineRequest> lines) {

    public record QuoteLineRequest(
            Optional<UUID> serviceId,

            @Schema(requiredMode = REQUIRED) @NotBlank @Size(max = 500)
            String description,

            @Schema(requiredMode = REQUIRED)
            @NotNull
            @DecimalMin(value = "0", inclusive = false)
            @Digits(integer = 9, fraction = 3)
            BigDecimal quantity,

            @Schema(requiredMode = REQUIRED) @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2)
            BigDecimal unitPrice) {}
}
