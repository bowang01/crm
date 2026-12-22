package nz.co.fernwork.crm.sales.quote;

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
import nz.co.fernwork.crm.shared.crypto.LinkTokens;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A sent quote (docs/domain-model.md, "Quotes"). The lines, amounts and tax rate are snapshots taken when
 * it was sent; only the status changes afterwards. A quote follows its lead for access: it has no
 * access-scope filter of its own, and owner and team only record who made it.
 */
@Entity
@Table(name = "quotes")
public class Quote extends BaseEntity {

    /** Valid until may lie at most this far after the issue date. */
    static final int MAX_VALID_DAYS = 365;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "lead_id", updatable = false)
    private UUID leadId;

    @Column(name = "project_id")
    private UUID projectId;

    @Column(name = "quote_number", nullable = false, updatable = false, length = 30)
    private String number;

    @Column(name = "title", nullable = false, updatable = false, length = 300)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private QuoteStatus status;

    @Column(name = "issue_date", nullable = false, updatable = false)
    private LocalDate issueDate;

    @Column(name = "valid_until", nullable = false, updatable = false)
    private LocalDate validUntil;

    @Column(name = "gst_rate", nullable = false, updatable = false, precision = 5, scale = 4)
    private BigDecimal gstRate;

    @Column(name = "subtotal_excl_gst", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "gst_amount", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal gst;

    @Column(name = "total_incl_gst", nullable = false, updatable = false, precision = 18, scale = 2)
    private BigDecimal total;

    @Column(name = "note", updatable = false)
    private String note;

    /** The secret of the customer link (docs/adr/0010-delivery-wrap-up.md); never changes. */
    @Column(name = "answer_token", nullable = false, updatable = false, length = 43)
    private String answerToken;

    @Column(name = "answered_at")
    private Instant answeredAt;

    @Column(name = "answered_by_name", length = 200)
    private String answeredByName;

    @Column(name = "answer_note", length = 1000)
    private String answerNote;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    protected Quote() {}

    /** A quote on a lead, sent today; valid until a date from today up to a year ahead. */
    static Quote sentForLead(
            UUID customerId,
            UUID leadId,
            String number,
            String title,
            LocalDate today,
            LocalDate validUntil,
            BigDecimal gstRate,
            QuoteAmounts amounts,
            Optional<String> note,
            UUID ownerId,
            Optional<UUID> teamId) {
        checkValidUntil(today, validUntil);
        Quote quote = new Quote();
        quote.customerId = customerId;
        quote.leadId = leadId;
        quote.number = number;
        quote.title = title;
        quote.status = QuoteStatus.SENT;
        quote.answerToken = LinkTokens.generate();
        quote.issueDate = today;
        quote.validUntil = validUntil;
        quote.gstRate = gstRate;
        quote.subtotal = amounts.subtotal();
        quote.gst = amounts.gst();
        quote.total = amounts.total();
        quote.note = note.orElse(null);
        quote.ownerId = ownerId;
        quote.teamId = teamId.orElse(null);
        return quote;
    }

    /** VALIDATION_FAILED unless valid until lies from today up to MAX_VALID_DAYS ahead. */
    static void checkValidUntil(LocalDate today, LocalDate validUntil) {
        if (validUntil.isBefore(today) || validUntil.isAfter(today.plusDays(MAX_VALID_DAYS))) {
            throw new CrmException(
                    ErrorCode.VALIDATION_FAILED,
                    "Valid until must be from today up to " + MAX_VALID_DAYS + " days ahead");
        }
    }

    /** The customer's answer, recorded by hand; a mistake can be put back. A hand change clears an online answer. */
    void changeStatus(QuoteStatus newStatus) {
        if (status == newStatus) {
            throw new CrmException(ErrorCode.CONFLICT, "The quote already has this status");
        }
        status = newStatus;
        answeredAt = null;
        answeredByName = null;
        answerNote = null;
    }

    /** Whether the customer can still answer: Sent, and today (in the tenant's time zone) is not past valid until. */
    boolean canBeAnswered(LocalDate today) {
        return status == QuoteStatus.SENT && !today.isAfter(validUntil);
    }

    /** The customer accepts online by typing their name. CONFLICT unless the quote can still be answered. */
    void acceptOnline(String name, LocalDate today, Instant now) {
        requireAnswerable(today);
        status = QuoteStatus.ACCEPTED;
        answeredAt = now;
        answeredByName = name;
        answerNote = null;
    }

    /** The customer declines online, with an optional reason. CONFLICT unless the quote can still be answered. */
    void declineOnline(Optional<String> reason, LocalDate today, Instant now) {
        requireAnswerable(today);
        status = QuoteStatus.DECLINED;
        answeredAt = now;
        answeredByName = null;
        answerNote = reason.orElse(null);
    }

    private void requireAnswerable(LocalDate today) {
        if (!canBeAnswered(today)) {
            throw new CrmException(ErrorCode.CONFLICT, "The quote can no longer be answered");
        }
    }

    String getAnswerToken() {
        return answerToken;
    }

    Optional<UUID> getLeadId() {
        return Optional.ofNullable(leadId);
    }

    Optional<UUID> getProjectId() {
        return Optional.ofNullable(projectId);
    }

    UUID getOwnerId() {
        return ownerId;
    }

    QuoteStatus getStatus() {
        return status;
    }

    BigDecimal getSubtotal() {
        return subtotal;
    }
}
