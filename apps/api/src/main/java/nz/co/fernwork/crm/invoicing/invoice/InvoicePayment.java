package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** Money received for an invoice made in the CRM. One recorded by mistake is removed, never changed. */
@Entity
@Table(name = "invoice_payments")
class InvoicePayment extends BaseEntity {

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;

    @Column(name = "paid_on", nullable = false, updatable = false)
    private LocalDate paidOn;

    @Column(name = "amount", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "reference", updatable = false)
    private String reference;

    protected InvoicePayment() {}

    static InvoicePayment of(
            UUID invoiceId, UUID requestId, LocalDate paidOn, BigDecimal amount, Optional<String> reference) {
        InvoicePayment payment = new InvoicePayment();
        payment.invoiceId = invoiceId;
        payment.requestId = requestId;
        payment.paidOn = paidOn;
        payment.amount = amount;
        payment.reference = reference.orElse(null);
        return payment;
    }

    void remove(Instant now) {
        markDeleted(now);
    }

    UUID getInvoiceId() {
        return invoiceId;
    }

    LocalDate getPaidOn() {
        return paidOn;
    }

    BigDecimal getAmount() {
        return amount;
    }

    Optional<String> getReference() {
        return Optional.ofNullable(reference);
    }
}
