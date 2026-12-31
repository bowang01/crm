package nz.co.fernwork.crm.sales.quote.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.quote.QuoteStatus;

/**
 * One quote with its lines. Amounts are as sent: subtotal and line totals exclude GST; gstRate is the rate
 * at the time (0 when the business was not registered). The customer is absent when it was deleted.
 * answerToken is the secret of the customer link (/q/{token}); the answered fields are set when the customer
 * answered online.
 */
public record QuoteResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String number,
        @Schema(requiredMode = REQUIRED) String title,
        @Schema(requiredMode = REQUIRED) QuoteStatus status,
        @Schema(requiredMode = REQUIRED) LocalDate issueDate,
        @Schema(requiredMode = REQUIRED) LocalDate validUntil,
        @Schema(requiredMode = REQUIRED) BigDecimal gstRate,
        @Schema(requiredMode = REQUIRED) BigDecimal subtotalExclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal gstAmount,
        @Schema(requiredMode = REQUIRED) BigDecimal totalInclGst,
        Optional<String> note,
        @Schema(requiredMode = REQUIRED) QuoteLeadResponse lead,
        Optional<QuoteCustomerResponse> customer,
        Optional<QuoteRefResponse> owner,
        @Schema(requiredMode = REQUIRED) List<QuoteLineResponse> lines,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) int version,
        @Schema(requiredMode = REQUIRED) String answerToken,
        Optional<Instant> answeredAt,
        Optional<String> answeredByName,
        Optional<String> answerNote) {

    public record QuoteRefResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name) {}

    /**
     * The lead of the quote. mayOpen is false for the maker of a quote whose lead is now out of their scope;
     * then the name is the quote's title.
     */
    public record QuoteLeadResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean mayOpen) {}

    /** The customer's name is shown also when the member may not open the customer. */
    public record QuoteCustomerResponse(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) boolean mayOpen) {}

    public record QuoteLineResponse(
            @Schema(requiredMode = REQUIRED) int lineNo,
            Optional<UUID> serviceId,
            @Schema(requiredMode = REQUIRED) String description,
            @Schema(requiredMode = REQUIRED) BigDecimal quantity,
            @Schema(requiredMode = REQUIRED) BigDecimal unitPrice,
            @Schema(requiredMode = REQUIRED) BigDecimal lineTotal) {}
}
