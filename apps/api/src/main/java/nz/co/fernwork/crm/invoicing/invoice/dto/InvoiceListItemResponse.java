package nz.co.fernwork.crm.invoicing.invoice.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Optional;

/** An invoice on the invoices page, with its project (empty when it was deleted) and customer. */
public record InvoiceListItemResponse(
        @Schema(requiredMode = REQUIRED) InvoiceResponse invoice,
        Optional<String> projectName,
        Optional<String> customerName) {}
