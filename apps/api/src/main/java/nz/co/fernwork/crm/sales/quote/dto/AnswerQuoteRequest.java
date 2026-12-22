package nz.co.fernwork.crm.sales.quote.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import nz.co.fernwork.crm.sales.quote.QuoteAnswerChoice;

/**
 * The customer's answer on the quote page. Accepting needs the typed name and the tick (confirmed); declining may
 * give a reason.
 */
public record AnswerQuoteRequest(
        @Schema(requiredMode = REQUIRED) @NotNull QuoteAnswerChoice answer,
        Optional<@Size(max = 200) String> name,
        boolean confirmed,
        Optional<@Size(max = 1000) String> reason) {}
