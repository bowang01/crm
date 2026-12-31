package nz.co.fernwork.crm.sales.quote.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import nz.co.fernwork.crm.sales.quote.QuoteStatus;

/** The customer's answer to a quote, recorded by hand. */
public record ChangeQuoteStatusRequest(
        @Schema(requiredMode = REQUIRED) @NotNull QuoteStatus status,
        @Schema(requiredMode = REQUIRED) int version) {}
