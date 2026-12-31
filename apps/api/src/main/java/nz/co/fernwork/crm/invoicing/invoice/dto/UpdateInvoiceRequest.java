package nz.co.fernwork.crm.invoicing.invoice.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceTaxMode;
import nz.co.fernwork.crm.invoicing.invoice.dto.CreateInvoiceRequest.InvoiceLineRequest;

/** Replaces the content of a draft made in the CRM. */
public record UpdateInvoiceRequest(
        @NotNull LocalDate issueDate,
        @NotNull LocalDate dueDate,
        Optional<@Size(max = 255) String> reference,
        @NotNull InvoiceTaxMode taxMode,
        @NotEmpty @Size(max = 100) List<@Valid @NotNull InvoiceLineRequest> lines,
        @NotNull Integer version) {}
