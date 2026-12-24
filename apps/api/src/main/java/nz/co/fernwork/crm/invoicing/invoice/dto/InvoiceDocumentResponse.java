package nz.co.fernwork.crm.invoicing.invoice.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.connection.InvoiceFormField;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceTaxMode;

/**
 * One whole invoice, laid out like in Xero. fromXero tells whether it was read from Xero just now; otherwise it
 * is what the CRM has. version is that of the CRM's invoice, to send with a change of a draft. Accounts, tax rates and themes come with their names when Xero's lists could be read.
 */
public record InvoiceDocumentResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) boolean fromXero,
        @Schema(requiredMode = REQUIRED) String contactName,
        @Schema(requiredMode = REQUIRED) LocalDate issueDate,
        @Schema(requiredMode = REQUIRED) LocalDate dueDate,
        Optional<String> invoiceNumber,
        Optional<String> reference,
        Optional<String> brandingTheme,
        @Schema(requiredMode = REQUIRED) String currency,
        @Schema(requiredMode = REQUIRED) InvoiceTaxMode taxMode,
        @Schema(requiredMode = REQUIRED) List<InvoiceDocumentLine> lines,
        @Schema(requiredMode = REQUIRED) BigDecimal subtotalExclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal gstAmount,
        @Schema(requiredMode = REQUIRED) BigDecimal totalInclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal amountPaid,
        @Schema(requiredMode = REQUIRED) BigDecimal amountDue,
        @Schema(requiredMode = REQUIRED) List<InvoiceFormField> hiddenFields,
        @Schema(requiredMode = REQUIRED) List<InvoiceDocumentPayment> payments,
        @Schema(requiredMode = REQUIRED) int version) {

    /** A payment on an invoice made in the CRM; those of an invoice in Xero are kept there. */
    public record InvoiceDocumentPayment(
            @Schema(requiredMode = REQUIRED) UUID id,
            @Schema(requiredMode = REQUIRED) LocalDate date,
            @Schema(requiredMode = REQUIRED) BigDecimal amount,
            Optional<String> reference) {}

    /** A line that is only text has no quantity and no price. */
    public record InvoiceDocumentLine(
            Optional<String> itemCode,
            @Schema(requiredMode = REQUIRED) String description,
            Optional<BigDecimal> quantity,
            Optional<BigDecimal> unitPrice,
            @Schema(requiredMode = REQUIRED) BigDecimal discountPercent,
            Optional<String> account,
            Optional<String> taxType,
            Optional<String> taxRate,
            @Schema(requiredMode = REQUIRED) BigDecimal taxAmount,
            @Schema(requiredMode = REQUIRED) BigDecimal amount,
            @Schema(requiredMode = REQUIRED) List<InvoiceDocumentTracking> tracking) {}

    public record InvoiceDocumentTracking(
            @Schema(requiredMode = REQUIRED) String category,
            @Schema(requiredMode = REQUIRED) String option) {}
}
