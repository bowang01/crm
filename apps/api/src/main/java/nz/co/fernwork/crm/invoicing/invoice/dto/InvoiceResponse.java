package nz.co.fernwork.crm.invoicing.invoice.dto;

import static io.swagger.v3.oas.annotations.media.Schema.RequiredMode.REQUIRED;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceSource;
import nz.co.fernwork.crm.invoicing.invoice.InvoiceStatus;

/**
 * An invoice made from a project. sourceInvoiceId is its id where source keeps it (Xero's InvoiceID); empty for
 * one made in the CRM, and for one Xero has not accepted yet. sharePercent is its subtotal as a percentage of the
 * quote's. Amounts are in the business's currency; the status, number, due date and amounts come from Xero once it
 * has answered. overdue is worked out for today in the business's time zone.
 */
public record InvoiceResponse(
        @Schema(requiredMode = REQUIRED) UUID id,
        @Schema(requiredMode = REQUIRED) InvoiceSource source,
        Optional<String> sourceInvoiceId,
        Optional<UUID> projectId,
        Optional<UUID> quoteId,
        @Schema(requiredMode = REQUIRED) InvoiceStatus status,
        Optional<String> invoiceNumber,
        @Schema(requiredMode = REQUIRED) BigDecimal sharePercent,
        @Schema(requiredMode = REQUIRED) LocalDate issueDate,
        @Schema(requiredMode = REQUIRED) LocalDate dueDate,
        @Schema(requiredMode = REQUIRED) BigDecimal subtotalExclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal gstAmount,
        @Schema(requiredMode = REQUIRED) BigDecimal totalInclGst,
        @Schema(requiredMode = REQUIRED) BigDecimal amountDue,
        @Schema(requiredMode = REQUIRED) BigDecimal amountPaid,
        @Schema(requiredMode = REQUIRED) boolean overdue,
        Optional<String> errorCode,
        Optional<Instant> lastSyncedAt,
        @Schema(requiredMode = REQUIRED) Instant createdAt,
        @Schema(requiredMode = REQUIRED) int version) {}
