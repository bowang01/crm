package nz.co.fernwork.crm.invoicing.invoice.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** What the form for a payment offers. An invoice made in the CRM needs no account; for one in Xero accounts is empty when problem is set and nothing was read before. */
public record InvoicePaymentFormResponse(
        Optional<String> problem,
        @Schema(requiredMode = REQUIRED) LocalDate today,
        @Schema(requiredMode = REQUIRED) boolean accountNeeded,
        @Schema(requiredMode = REQUIRED) List<InvoicePaymentAccount> accounts) {

    public record InvoicePaymentAccount(
            @Schema(requiredMode = REQUIRED) String id,
            @Schema(requiredMode = REQUIRED) String name) {}
}
