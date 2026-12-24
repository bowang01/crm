package nz.co.fernwork.crm.invoicing.invoice.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;

/** How many invoices the member may see in each of Xero's tabs. */
public record InvoiceCountsResponse(
        @Schema(requiredMode = REQUIRED) long draft,
        @Schema(requiredMode = REQUIRED) long submitted,
        @Schema(requiredMode = REQUIRED) long authorised) {}
