package nz.co.fernwork.crm.invoicing.invoice.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A quote of the project that an invoice can be made from, with the lines that fill the form. invoicedExclGst is
 * what its invoices already come to.
 */
public record InvoiceQuoteOptionResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) String number,
        @Schema(requiredMode = REQUIRED) String title,
        @Schema(requiredMode = REQUIRED) String status,
        @Schema(requiredMode = REQUIRED) LocalDate issueDate,
        @Schema(requiredMode = REQUIRED) BigDecimal subtotalExclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal totalInclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal gstRate,
        @Schema(requiredMode = REQUIRED) BigDecimal invoicedExclGst,
        @Schema(requiredMode = REQUIRED) List<InvoiceQuoteLine> lines) {

    public record InvoiceQuoteLine(
            @Schema(requiredMode = REQUIRED) String description,
            @Schema(requiredMode = REQUIRED) BigDecimal quantity,
            @Schema(requiredMode = REQUIRED) BigDecimal unitPrice) {}
}
