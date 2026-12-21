package nz.co.fernwork.crm.invoicing.invoice.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;

/** Makes an invoice in Xero from a project: one of its quotes, and the share of it to invoice (100 for all of it). */
public record CreateInvoiceRequest(
        @NotNull UUID projectId,
        @NotNull UUID quoteId,
        @NotNull @DecimalMin("0.01") @DecimalMax("100.00") BigDecimal sharePercent) {}
