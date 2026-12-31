package nz.co.fernwork.crm.invoicing.invoice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceSource;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceTaxMode;

/**
 * Makes an invoice from a project and one of its quotes. source is where the form said it would be made, in Xero or in
 * the CRM; when that has changed since, the answer is INVOICE_SOURCE_CHANGED. The lines are what the member left in the form,
 * which can be more or less than the quote. The same requestId never makes a second invoice.
 * approve makes an approved invoice, which is in the accounts at once; otherwise it is a draft.
 */
public record CreateInvoiceRequest(
        @NotNull InvoiceSource source,
        @NotNull UUID requestId,
        @NotNull UUID projectId,
        @NotNull UUID quoteId,
        @NotNull LocalDate issueDate,
        @NotNull LocalDate dueDate,
        Optional<@Size(max = 255) String> reference,
        Optional<@Size(max = 40) String> brandingThemeId,
        @NotNull InvoiceTaxMode taxMode,
        @NotNull Boolean approve,
        @NotEmpty @Size(max = 100) List<@Valid @NotNull InvoiceLineRequest> lines) {

    /** Without an account or tax rate the line gets the default account and the GST of the quote. */
    public record InvoiceLineRequest(
            Optional<@Size(max = 30) String> itemCode,
            @NotBlank @Size(max = 4000) String description,

            @NotNull @PositiveOrZero @Digits(integer = 7, fraction = 4)
            BigDecimal quantity,

            @NotNull @Digits(integer = 10, fraction = 4) BigDecimal unitPrice,
            Optional<@PositiveOrZero @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal> discountPercent,
            Optional<@Size(max = 10) String> accountCode,
            Optional<@Size(max = 50) String> taxType,
            @NotNull @Size(max = 2) List<@Valid @NotNull InvoiceTrackingRequest> tracking) {}

    /** The chosen option of a tracking category. */
    public record InvoiceTrackingRequest(
            @NotBlank @Size(max = 40) String categoryId,
            @NotBlank @Size(max = 40) String optionId) {}
}
