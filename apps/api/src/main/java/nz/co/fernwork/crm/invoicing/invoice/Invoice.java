package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.invoicing.provider.XeroClient.XeroInvoice;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * An invoice made in Xero from a project (docs/domain-model.md, "Invoices"). It follows its project for access, so
 * it has no access-scope filter of its own; owner and team are those of the project when it was made. The
 * CRM's calculation stands until Xero's amounts are copied; from then on Xero is the source of truth.
 */
@Entity
@Table(name = "invoices")
class Invoice extends BaseEntity {

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "quote_id", nullable = false, updatable = false)
    private UUID quoteId;

    @Column(name = "share_percent", nullable = false, updatable = false, precision = 5, scale = 2)
    private BigDecimal sharePercent;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private InvoiceStatus status;

    @Column(name = "xero_invoice_id", length = 40)
    private String xeroInvoiceId;

    @Column(name = "invoice_number", length = 50)
    private String invoiceNumber;

    @Column(name = "issue_date", nullable = false, updatable = false)
    private LocalDate issueDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "gst_rate", nullable = false, updatable = false, precision = 5, scale = 4)
    private BigDecimal gstRate;

    @Column(name = "subtotal_excl_gst", nullable = false, precision = 18, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "gst_amount", nullable = false, precision = 18, scale = 2)
    private BigDecimal gst;

    @Column(name = "total_incl_gst", nullable = false, precision = 18, scale = 2)
    private BigDecimal total;

    @Column(name = "amount_due", nullable = false, precision = 18, scale = 2)
    private BigDecimal amountDue;

    @Column(name = "amount_paid", nullable = false, precision = 18, scale = 2)
    private BigDecimal amountPaid;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "lines", nullable = false, updatable = false)
    private String lines;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "contact", nullable = false, updatable = false)
    private String contact;

    @Column(name = "error_code", length = 50)
    private String errorCode;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "overdue_notified_at")
    private Instant overdueNotifiedAt;

    protected Invoice() {}

    /** An invoice waiting for the background job to make it in Xero. */
    static Invoice creating(
            UUID customerId,
            UUID projectId,
            UUID quoteId,
            BigDecimal sharePercent,
            LocalDate issueDate,
            LocalDate dueDate,
            BigDecimal gstRate,
            InvoiceAmounts amounts,
            String linesJson,
            String contactJson,
            UUID ownerId,
            Optional<UUID> teamId) {
        Invoice invoice = new Invoice();
        invoice.customerId = customerId;
        invoice.projectId = projectId;
        invoice.quoteId = quoteId;
        invoice.sharePercent = sharePercent;
        invoice.status = InvoiceStatus.CREATING;
        invoice.issueDate = issueDate;
        invoice.dueDate = dueDate;
        invoice.gstRate = gstRate;
        invoice.subtotal = amounts.subtotal();
        invoice.gst = amounts.gst();
        invoice.total = amounts.total();
        invoice.amountDue = amounts.total();
        invoice.amountPaid = BigDecimal.ZERO.setScale(2);
        invoice.lines = linesJson;
        invoice.contact = contactJson;
        invoice.ownerId = ownerId;
        invoice.teamId = teamId.orElse(null);
        return invoice;
    }

    /** Xero accepted the invoice: what Xero says replaces the CRM's calculation. */
    void markCreated(XeroInvoice xero, Instant now, LocalDate today) {
        if (status != InvoiceStatus.CREATING) {
            return;
        }
        xeroInvoiceId = xero.id();
        errorCode = null;
        applyFromXero(xero, now, today);
    }

    /** Xero refused the invoice or could not be reached. Only a waiting invoice can fail. */
    void markFailed(String code) {
        if (status == InvoiceStatus.CREATING) {
            status = InvoiceStatus.FAILED;
            errorCode = code;
        }
    }

    /** The member's "try again" for an invoice that failed. CONFLICT for any other state. */
    void retry() {
        if (status != InvoiceStatus.FAILED) {
            throw new CrmException(ErrorCode.CONFLICT, "Only a failed invoice can be tried again");
        }
        status = InvoiceStatus.CREATING;
        errorCode = null;
    }

    /**
     * Copies what Xero knows: status (when this version knows it), number, due date and amounts. An overdue
     * notice that was sent is forgotten when the due date no longer makes the invoice overdue, so a later
     * delay can be told again.
     */
    void applyFromXero(XeroInvoice xero, Instant now, LocalDate today) {
        InvoiceStatus.fromXero(xero.status()).ifPresent(known -> status = known);
        xero.number().ifPresent(number -> invoiceNumber = number);
        dueDate = xero.dueDate();
        subtotal = xero.subtotal();
        gst = xero.tax();
        total = xero.total();
        amountDue = xero.amountDue();
        amountPaid = xero.amountPaid();
        lastSyncedAt = now;
        if (!overdue(today)) {
            overdueNotifiedAt = null;
        }
    }

    /** Xero was asked about the invoice but did not know it; it goes to the back of the queue. */
    void markSyncAsked(Instant now) {
        lastSyncedAt = now;
    }

    /** Authorised, something still unpaid, and the due date has passed (today in the business's time zone). */
    boolean overdue(LocalDate today) {
        return status == InvoiceStatus.AUTHORISED && amountDue.signum() > 0 && dueDate.isBefore(today);
    }

    /** Whether the owner still has to be told that the invoice is overdue. */
    boolean overdueNoticeDue(LocalDate today) {
        return overdue(today) && overdueNotifiedAt == null;
    }

    void markOverdueNotified(Instant now) {
        overdueNotifiedAt = now;
    }

    UUID getCustomerId() {
        return customerId;
    }

    UUID getProjectId() {
        return projectId;
    }

    UUID getQuoteId() {
        return quoteId;
    }

    UUID getOwnerId() {
        return ownerId;
    }

    BigDecimal getGstRate() {
        return gstRate;
    }

    BigDecimal getSharePercent() {
        return sharePercent;
    }

    InvoiceStatus getStatus() {
        return status;
    }

    Optional<String> getXeroInvoiceId() {
        return Optional.ofNullable(xeroInvoiceId);
    }

    Optional<String> getInvoiceNumber() {
        return Optional.ofNullable(invoiceNumber);
    }

    LocalDate getIssueDate() {
        return issueDate;
    }

    LocalDate getDueDate() {
        return dueDate;
    }

    BigDecimal getSubtotal() {
        return subtotal;
    }

    BigDecimal getGst() {
        return gst;
    }

    BigDecimal getTotal() {
        return total;
    }

    BigDecimal getAmountDue() {
        return amountDue;
    }

    BigDecimal getAmountPaid() {
        return amountPaid;
    }

    String getLines() {
        return lines;
    }

    String getContact() {
        return contact;
    }

    Optional<String> getErrorCode() {
        return Optional.ofNullable(errorCode);
    }

    Optional<Instant> getLastSyncedAt() {
        return Optional.ofNullable(lastSyncedAt);
    }
}
