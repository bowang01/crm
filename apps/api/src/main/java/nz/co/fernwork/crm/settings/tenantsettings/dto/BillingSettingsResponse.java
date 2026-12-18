package nz.co.fernwork.crm.settings.tenantsettings.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;

/** Numbering and terms of quotes and invoices. Invoices are used from phase 2. */
public record BillingSettingsResponse(
        @Schema(requiredMode = REQUIRED) String quotePrefix,
        @Schema(requiredMode = REQUIRED) int nextQuoteNumber,
        @Schema(requiredMode = REQUIRED) int quoteValidDays,
        Optional<String> quoteTerms,
        @Schema(requiredMode = REQUIRED) String invoicePrefix,
        @Schema(requiredMode = REQUIRED) int nextInvoiceNumber,
        @Schema(requiredMode = REQUIRED) int paymentDays,
        Optional<String> invoiceNote,
        @Schema(requiredMode = REQUIRED) int version) {}
