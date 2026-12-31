package nz.co.fernwork.crm.invoicing.connection.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import nz.co.fernwork.crm.invoicing.connection.InvoiceFormField;

/**
 * The Xero account that invoice lines are booked to by default, e.g. 200 (Sales), what the form hides, and whether new
 * invoices are made in Xero or in the CRM (docs/adr/0014).
 */
public record UpdateXeroSettingsRequest(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9._-]{1,10}") String salesAccountCode,
        @NotNull @Size(max = 8) List<@NotNull InvoiceFormField> hiddenInvoiceFields,
        @NotNull Boolean newInvoicesInXero,
        int version) {}
