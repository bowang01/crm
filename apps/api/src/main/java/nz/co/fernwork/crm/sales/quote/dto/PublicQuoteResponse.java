package nz.co.fernwork.crm.sales.quote.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.sales.quote.QuoteStatus;

/**
 * What the customer sees on the page of a quote link (docs/adr/0010-delivery-wrap-up.md): what the PDF shows, and
 * whether the quote can still be answered. No ids of the CRM's records and nothing about members.
 */
public record PublicQuoteResponse(
        @Schema(requiredMode = REQUIRED) PublicBusiness business,
        @Schema(requiredMode = REQUIRED) String number,
        @Schema(requiredMode = REQUIRED) String title,
        @Schema(requiredMode = REQUIRED) String customerName,
        @Schema(requiredMode = REQUIRED) QuoteStatus status,
        @Schema(requiredMode = REQUIRED) LocalDate issueDate,
        @Schema(requiredMode = REQUIRED) LocalDate validUntil,
        @Schema(requiredMode = REQUIRED) boolean expired,
        @Schema(requiredMode = REQUIRED) boolean canAnswer,
        @Schema(requiredMode = REQUIRED) String currency,
        @Schema(requiredMode = REQUIRED) BigDecimal gstRate,
        @Schema(requiredMode = REQUIRED) BigDecimal subtotalExclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal gstAmount,
        @Schema(requiredMode = REQUIRED) BigDecimal totalInclGst,
        Optional<String> note,
        Optional<String> terms,
        @Schema(requiredMode = REQUIRED) List<PublicLine> lines,
        Optional<Instant> answeredAt) {

    public record PublicBusiness(
            @Schema(requiredMode = REQUIRED) String name,
            Optional<String> address,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> website,
            Optional<String> gstNumber) {}

    public record PublicLine(
            @Schema(requiredMode = REQUIRED) String description,
            @Schema(requiredMode = REQUIRED) BigDecimal quantity,
            @Schema(requiredMode = REQUIRED) BigDecimal unitPrice,
            @Schema(requiredMode = REQUIRED) BigDecimal lineTotal) {}
}
