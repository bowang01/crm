package nz.co.fernwork.crm.invoicing.invoice.dto;

import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus;

/**
 * Moves an invoice to another status, in Xero too. from and totalInclGst are what the member saw: when Xero has
 * something else by now, nothing changes and the answer is INVOICE_CHANGED. version is compared only for an invoice
 * made in the CRM, because the hourly sync changes it for one in Xero.
 */
public record ChangeInvoiceStatusRequest(
        @NotNull InvoiceStatus from,
        @NotNull InvoiceStatus to,
        @NotNull BigDecimal totalInclGst,
        @NotNull Integer version) {}
