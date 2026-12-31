package nz.co.fernwork.crm.invoicing.invoice;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Duration;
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
 * it has no access-scope filter of its own; owner and team are those of the project and
 * move with it (MoveInvoicesHandOverListener). The CRM's calculation stands until Xero's amounts are copied; from then on Xero is the source of truth.
 */
@Entity
@Table(name = "invoices")
class Invoice extends BaseEntity {

    /** Longer than all calls of one change can take; a change that runs longer was cut off. */
    private static final Duration CHANGE_LIMIT = Duration.ofMinutes(3);

    private static final BigDecimal BUYER_DETAILS_ABOVE = new BigDecimal("1000");

    // Who it belongs to; access follows the project

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    // What it was made from

    @Column(name = "customer_id", updatable = false)
    private UUID customerId;

    @Column(name = "project_id", updatable = false)
    private UUID projectId;

    @Column(name = "quote_id", updatable = false)
    private UUID quoteId;

    @Column(name = "share_percent", nullable = false, precision = 9, scale = 2)
    private BigDecimal sharePercent;

    // Where it is kept, and its id there

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, updatable = false, length = 30)
    private InvoiceSource source = InvoiceSource.XERO;

    @Column(name = "source_invoice_id", length = 40)
    private String sourceInvoiceId;

    // What the member chose in the form

    @Column(name = "request_id", updatable = false)
    private UUID requestId;

    @Column(name = "approve", nullable = false, updatable = false)
    private boolean approve;

    @Column(name = "reference")
    private String reference;

    @Column(name = "branding_theme_id", updatable = false, length = 40)
    private String brandingThemeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "tax_mode", nullable = false, length = 30)
    private InvoiceTaxMode taxMode;

    // Status and dates

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private InvoiceStatus status;

    @Column(name = "invoice_number", length = 50)
    private String invoiceNumber;

    @Column(name = "issue_date", nullable = false)
    private LocalDate issueDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "paid_at")
    private Instant paidAt;

    // Amounts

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

    // Content: the lines, the buyer, and the business as printed once an invoice made in the CRM is approved

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "lines", nullable = false)
    private String lines;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "contact", nullable = false)
    private String contact;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "issuer")
    private String issuer;

    // Sync with Xero and changes in progress

    @Column(name = "error_code", length = 50)
    private String errorCode;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "change_started_at")
    private Instant changeStartedAt;

    @Column(name = "payment_request_id")
    private UUID paymentRequestId;

    @Column(name = "overdue_notified_at")
    private Instant overdueNotifiedAt;

    protected Invoice() {}

    /** An invoice waiting for the background job to make it in Xero. */
    static Invoice creating(
            UUID requestId,
            UUID customerId,
            UUID projectId,
            UUID quoteId,
            BigDecimal sharePercent,
            InvoiceContent content,
            LocalDate issueDate,
            LocalDate dueDate,
            BigDecimal gstRate,
            InvoiceAmounts amounts,
            String linesJson,
            String contactJson,
            UUID ownerId,
            Optional<UUID> teamId) {
        Invoice invoice = new Invoice();
        invoice.requestId = requestId;
        invoice.customerId = customerId;
        invoice.projectId = projectId;
        invoice.quoteId = quoteId;
        invoice.sharePercent = sharePercent;
        invoice.reference = content.reference().orElse(null);
        invoice.brandingThemeId = content.brandingThemeId().orElse(null);
        invoice.taxMode = content.taxMode();
        invoice.approve = content.approve();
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

    /** Makes a new invoice one the CRM keeps itself: a draft at once, and nothing goes to Xero. */
    Invoice keptInCrm() {
        source = InvoiceSource.CRM;
        status = InvoiceStatus.DRAFT;
        return this;
    }

    boolean own() {
        return source == InvoiceSource.CRM;
    }

    /** An issued invoice of which the CRM has the only original: it is kept for the tax records. */
    boolean keptForRecords() {
        return own()
                && (status == InvoiceStatus.AUTHORISED
                        || status == InvoiceStatus.PAID
                        || status == InvoiceStatus.VOIDED);
    }

    /** Whether the CRM can send it to the customer. */
    boolean sendable() {
        return own() && (status == InvoiceStatus.AUTHORISED || status == InvoiceStatus.PAID);
    }

    /** Replaces the content of a draft made in the CRM. CONFLICT for any other invoice. */
    void changeDraft(
            InvoiceContent content,
            LocalDate newIssueDate,
            LocalDate newDueDate,
            InvoiceAmounts amounts,
            BigDecimal newSharePercent,
            String linesJson) {
        if (!own() || status != InvoiceStatus.DRAFT) {
            throw new CrmException(ErrorCode.CONFLICT, "Only a draft made in the CRM can be changed");
        }
        reference = content.reference().orElse(null);
        taxMode = content.taxMode();
        issueDate = newIssueDate;
        dueDate = newDueDate;
        subtotal = amounts.subtotal();
        gst = amounts.gst();
        total = amounts.total();
        amountDue = amounts.total();
        sharePercent = newSharePercent;
        lines = linesJson;
    }

    /**
     * What New Zealand asks for on an invoice (taxable supply information): the GST number of a registered business,
     * no GST from any other, and from $1,000 a way to tell who the buyer is.
     */
    void requireIssuable(InvoiceIssuer business, InvoiceBuyer buyer) {
        boolean gstFits =
                business.gstRegistered() ? business.gstNumber().isPresent() : taxMode == InvoiceTaxMode.NO_TAX;
        if (!gstFits) {
            throw new CrmException(ErrorCode.INVOICE_GST_DETAILS);
        }
        if (business.gstRegistered() && total.compareTo(BUYER_DETAILS_ABOVE) > 0 && !buyer.identified()) {
            throw new CrmException(ErrorCode.INVOICE_BUYER_DETAILS);
        }
    }

    /** Approves a draft made in the CRM: from now on its number and content are fixed. */
    void issue(String number, String issuerJson, String buyerJson, Instant now) {
        requireChange(InvoiceStatus.AUTHORISED);
        status = InvoiceStatus.AUTHORISED;
        invoiceNumber = number;
        issuer = issuerJson;
        contact = buyerJson;
        issuedAt = now;
    }

    /** The other changes of an invoice made in the CRM. INVOICE_HAS_PAYMENTS when a paid one would be voided. */
    void moveTo(InvoiceStatus next) {
        requireChange(next);
        if (next == InvoiceStatus.AUTHORISED) {
            throw new IllegalStateException("An invoice is approved by issuing it");
        }
        if (next == InvoiceStatus.VOIDED && amountPaid.signum() > 0) {
            throw new CrmException(ErrorCode.INVOICE_HAS_PAYMENTS);
        }
        status = next;
        if (next == InvoiceStatus.VOIDED || next == InvoiceStatus.DELETED) {
            amountDue = BigDecimal.ZERO.setScale(2);
        }
    }

    private void requireChange(InvoiceStatus next) {
        if (!own() || !status.mayBecome(next)) {
            throw new CrmException(ErrorCode.CONFLICT, "An invoice cannot go from " + status + " to " + next);
        }
    }

    /** Money received for an invoice made in the CRM. Returns whether it is now paid in full. */
    boolean receivePayment(BigDecimal amount, Instant now) {
        if (!own() || status != InvoiceStatus.AUTHORISED || amount.signum() <= 0 || amount.compareTo(amountDue) > 0) {
            throw new CrmException(ErrorCode.CONFLICT, "The payment does not fit the invoice");
        }
        amountPaid = amountPaid.add(amount);
        amountDue = amountDue.subtract(amount);
        if (amountDue.signum() == 0) {
            status = InvoiceStatus.PAID;
            paidAt = now;
            return true;
        }
        return false;
    }

    /** A payment recorded by mistake is taken back. */
    void takeBackPayment(BigDecimal amount) {
        if (!own() || amount.compareTo(amountPaid) > 0) {
            throw new CrmException(ErrorCode.CONFLICT, "The payment is not on the invoice");
        }
        amountPaid = amountPaid.subtract(amount);
        amountDue = amountDue.add(amount);
        status = InvoiceStatus.AUTHORISED;
        paidAt = null;
    }

    InvoiceSource getSource() {
        return source;
    }

    /** The business as printed on it, as JSON; empty until it is issued. */
    Optional<String> getIssuer() {
        return Optional.ofNullable(issuer);
    }

    /** Xero accepted the invoice: what Xero says replaces the CRM's calculation. */
    void markCreated(XeroInvoice xero, Instant now, LocalDate today) {
        if (status != InvoiceStatus.CREATING) {
            return;
        }
        sourceInvoiceId = xero.id();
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
     *
     * @return whether the customer has now paid it in full. False for one settled by a credit note alone.
     */
    boolean applyFromXero(XeroInvoice xero, Instant now, LocalDate today) {
        boolean paidBefore = status == InvoiceStatus.PAID;
        InvoiceStatus.fromXero(xero.status()).ifPresent(known -> status = known);
        xero.number().ifPresent(number -> invoiceNumber = number);
        dueDate = xero.dueDate();
        subtotal = xero.subtotal();
        gst = xero.tax();
        total = xero.total();
        amountDue = xero.amountDue();
        amountPaid = xero.amountPaid();
        lastSyncedAt = now;
        if (status != InvoiceStatus.PAID) {
            paidAt = null;
        } else if (!paidBefore) {
            paidAt = now;
        }
        if (!overdue(today)) {
            overdueNotifiedAt = null;
        }
        return !paidBefore && status == InvoiceStatus.PAID && amountPaid.signum() > 0;
    }

    /** A member's change in Xero begins. INVOICE_BUSY while another one runs. */
    void startChange(Instant now) {
        if (changeStartedAt != null && changeStartedAt.plus(CHANGE_LIMIT).isAfter(now)) {
            throw new CrmException(ErrorCode.INVOICE_BUSY);
        }
        changeStartedAt = now;
    }

    void endChange() {
        changeStartedAt = null;
    }

    /** A payment is about to be sent to Xero; saved first, so the same one sent again is recognised. */
    void markPaymentSent(UUID requestId) {
        paymentRequestId = requestId;
    }

    Optional<UUID> getPaymentRequestId() {
        return Optional.ofNullable(paymentRequestId);
    }

    /** Whether Xero's answer was saved after this moment, so an answer from before it is old news. */
    boolean syncedAfter(Instant moment) {
        return lastSyncedAt != null && lastSyncedAt.isAfter(moment);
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

    Optional<UUID> getCustomerId() {
        return Optional.ofNullable(customerId);
    }

    Optional<UUID> getProjectId() {
        return Optional.ofNullable(projectId);
    }

    Optional<UUID> getQuoteId() {
        return Optional.ofNullable(quoteId);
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

    Optional<String> getReference() {
        return Optional.ofNullable(reference);
    }

    Optional<String> getBrandingThemeId() {
        return Optional.ofNullable(brandingThemeId);
    }

    /** Whether the member asked for an approved invoice instead of a draft. */
    boolean isApprove() {
        return approve;
    }

    InvoiceTaxMode getTaxMode() {
        return taxMode;
    }

    InvoiceStatus getStatus() {
        return status;
    }

    /** The invoice's id where it is kept, as named by source; empty for one made in the CRM. */
    Optional<String> getSourceInvoiceId() {
        return Optional.ofNullable(sourceInvoiceId);
    }

    /** The id to ask Xero with: empty unless the invoice is kept in Xero and Xero has accepted it. */
    Optional<String> xeroInvoiceId() {
        return source == InvoiceSource.XERO ? Optional.ofNullable(sourceInvoiceId) : Optional.empty();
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
