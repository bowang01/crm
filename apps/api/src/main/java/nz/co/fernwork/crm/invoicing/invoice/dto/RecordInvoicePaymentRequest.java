package nz.co.fernwork.crm.invoicing.invoice.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

/**
 * A payment of the customer. For an invoice in Xero it is booked there, on the bank account of accountId. amountDue is what the member
 * saw as unpaid: when it is something else by now, nothing is booked and the answer is INVOICE_CHANGED. The same
 * requestId is not booked twice.
 */
public record RecordInvoicePaymentRequest(
        @NotNull UUID requestId,
        Optional<@Size(max = 40) String> accountId,
        @NotNull LocalDate date,

        @NotNull @Positive @Digits(integer = 10, fraction = 2)
        BigDecimal amount,

        @NotNull BigDecimal amountDue,
        Optional<@Size(max = 255) String> reference) {}
