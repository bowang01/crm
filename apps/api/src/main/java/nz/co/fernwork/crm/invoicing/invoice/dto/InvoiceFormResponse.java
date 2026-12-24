package nz.co.fernwork.crm.invoicing.invoice.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.connection.InvoiceFormField;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceSource;

/**
 * What the invoice form offers: the CRM's defaults and the lists of the connected Xero organisation. The lists
 * are empty when problem is set (RECONNECT_NEEDED or UNAVAILABLE); an invoice can then still be made with the
 * defaults. source tells where the invoice will be made: in the CRM when no Xero organisation is connected. There
 * gstRegistered and bankAccountMissing follow the company profile. One set per business, so not paginated.
 */
public record InvoiceFormResponse(
        Optional<String> problem,
        @Schema(requiredMode = REQUIRED) InvoiceSource source,
        @Schema(requiredMode = REQUIRED) boolean gstRegistered,
        @Schema(requiredMode = REQUIRED) boolean bankAccountMissing,
        @Schema(requiredMode = REQUIRED) String currency,
        @Schema(requiredMode = REQUIRED) LocalDate issueDate,
        @Schema(requiredMode = REQUIRED) int paymentDays,
        @Schema(requiredMode = REQUIRED) String salesAccountCode,
        @Schema(requiredMode = REQUIRED) List<InvoiceFormField> hiddenFields,
        @Schema(requiredMode = REQUIRED) List<InvoiceBrandingTheme> brandingThemes,
        @Schema(requiredMode = REQUIRED) List<InvoiceAccount> accounts,
        @Schema(requiredMode = REQUIRED) List<InvoiceTaxRate> taxRates,
        @Schema(requiredMode = REQUIRED) List<InvoiceItem> items,
        @Schema(requiredMode = REQUIRED) List<InvoiceTrackingCategory> trackingCategories) {

    public record InvoiceBrandingTheme(
            @Schema(requiredMode = REQUIRED) String id,
            @Schema(requiredMode = REQUIRED) String name) {}

    public record InvoiceAccount(
            @Schema(requiredMode = REQUIRED) String code,
            @Schema(requiredMode = REQUIRED) String name,
            Optional<String> taxType) {}

    /** The rate is a percentage, 15 for 15%. */
    public record InvoiceTaxRate(
            @Schema(requiredMode = REQUIRED) String taxType,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) BigDecimal ratePercent) {}

    public record InvoiceItem(
            @Schema(requiredMode = REQUIRED) String code,
            @Schema(requiredMode = REQUIRED) String name,
            Optional<String> description,
            Optional<BigDecimal> unitPrice,
            Optional<String> accountCode,
            Optional<String> taxType) {}

    public record InvoiceTrackingCategory(
            @Schema(requiredMode = REQUIRED) String id,
            @Schema(requiredMode = REQUIRED) String name,
            @Schema(requiredMode = REQUIRED) List<InvoiceTrackingOption> options) {}

    public record InvoiceTrackingOption(
            @Schema(requiredMode = REQUIRED) String id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
