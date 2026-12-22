package nz.co.fernwork.crm.sales.lead;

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
import nz.co.fernwork.crm.sales.customer.LeadPerson;
import nz.co.fernwork.crm.sales.customer.PrivacyNoticeStatus;
import nz.co.fernwork.crm.sales.lead.LeadPipeline.Stage;
import nz.co.fernwork.crm.sales.project.WonLead;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LeadOutcome;
import nz.co.fernwork.crm.shared.persistence.OwnedEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * An enquiry for one job, from the first contact to Won, Lost or Disqualified (docs/domain-model.md,
 * "Leads"). It keeps the person's details as they were given. A lead has a quote when it has an amount:
 * only quotes set it (Sprint 5). A closed lead (closedAt set) cannot be edited.
 */
@Entity
@Table(name = "leads")
public class Lead extends OwnedEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "person_name", nullable = false, length = 200)
    private String personName;

    @Column(name = "company_name", length = 200)
    private String companyName;

    @Column(name = "job_title", length = 100)
    private String jobTitle;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "email", length = 256)
    private String email;

    @Column(name = "stage_id", nullable = false)
    private UUID stageId;

    @Column(name = "enquiry_type_id")
    private UUID enquiryTypeId;

    @Column(name = "description")
    private String description;

    @Column(name = "site_address", length = 500)
    private String siteAddress;

    @Column(name = "wanted_date")
    private LocalDate wantedDate;

    @Column(name = "amount", precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "expected_close_date")
    private LocalDate expectedCloseDate;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_reason", length = 500)
    private String closedReason;

    @Column(name = "source_id", updatable = false)
    private UUID sourceId;

    @Column(name = "source_detail", length = 300, updatable = false)
    private String sourceDetail;

    @Enumerated(EnumType.STRING)
    @Column(name = "privacy_notice_status", nullable = false, length = 30)
    private PrivacyNoticeStatus privacyNoticeStatus;

    @Column(name = "privacy_notified_at")
    private Instant privacyNotifiedAt;

    protected Lead() {}

    /**
     * A new lead at the first open stage. Data from a third-party source needs a privacy notice (IPP3A); without
     * a source the data counts as given by the person. The caller saves the lead, then the returned first history
     * row.
     */
    static Lead create(
            UUID customerId,
            LeadJob job,
            LeadPerson person,
            Optional<UUID> sourceId,
            Optional<String> sourceDetail,
            boolean thirdPartySource,
            UUID ownerId,
            Optional<UUID> teamId,
            LeadPipeline pipeline) {
        Lead lead = new Lead();
        lead.customerId = customerId;
        lead.personName = person.name();
        lead.companyName = person.companyName().orElse(null);
        lead.jobTitle = person.jobTitle().orElse(null);
        lead.phone = person.phone().orElse(null);
        lead.email = person.email().orElse(null);
        lead.sourceId = sourceId.orElse(null);
        lead.sourceDetail = sourceDetail.orElse(null);
        lead.privacyNoticeStatus = thirdPartySource ? PrivacyNoticeStatus.PENDING : PrivacyNoticeStatus.NOT_REQUIRED;
        Stage first = pipeline.first();
        lead.requireQuoteFor(first);
        lead.stageId = first.id();
        lead.assignOwner(ownerId, teamId);
        lead.writeJob(job);
        return lead;
    }

    /** The history row of the creation; written after the lead is saved, so it has an id. */
    LeadStageHistory creationHistory(Instant now) {
        return new LeadStageHistory(getId(), Optional.empty(), stageId, Optional.empty(), Optional.empty(), false, now);
    }

    /** The job details; refused once the lead is closed. */
    void change(LeadJob job) {
        requireOpen();
        writeJob(job);
    }

    /**
     * A normal move (docs/domain-model.md, "Stages"): to the next open stage, or closing to Lost when the
     * lead has a quote and to Disqualified when not, with a reason. A stage that needs a quote needs one.
     * Winning has its own path (Sprint 5).
     */
    LeadStageHistory moveTo(LeadPipeline pipeline, UUID targetId, Optional<String> reason, Instant now) {
        requireOpen();
        Stage current = pipeline.stage(stageId);
        Stage target = pipeline.stage(targetId);
        if (target.is(LeadOutcome.WON)) {
            throw new CrmException(ErrorCode.CONFLICT, "A lead is won through winning it");
        }
        if (target.isOpen()) {
            if (!pipeline.next(current).map(Stage::id).equals(Optional.of(targetId))) {
                throw new CrmException(ErrorCode.CONFLICT, "Only the next stage is a normal move");
            }
            requireQuoteFor(target);
        } else if (target.is(LeadOutcome.LOST)) {
            requireQuoteFor(target);
        } else if (hasQuote()) {
            throw new CrmException(ErrorCode.CONFLICT, "A lead with a quote is lost, not disqualified");
        }
        return change(current, target, reason, false, now);
    }

    /**
     * A correction (role switch "correct"): any other stage, also reopening a closed lead. Stages that need
     * a quote, and Lost, only with a quote; closing needs a reason. A won lead cannot be corrected, because
     * its project exists; winning has its own path.
     */
    LeadStageHistory correct(LeadPipeline pipeline, UUID targetId, Optional<String> reason, Instant now) {
        Stage current = pipeline.stage(stageId);
        if (current.is(LeadOutcome.WON)) {
            throw new CrmException(ErrorCode.LEAD_WON);
        }
        Stage target = pipeline.stage(targetId);
        if (target.id().equals(current.id())) {
            throw new CrmException(ErrorCode.CONFLICT, "The lead is already at this stage");
        }
        if (target.is(LeadOutcome.WON)) {
            throw new CrmException(ErrorCode.CONFLICT, "A lead is won through winning it");
        }
        requireQuoteFor(target);
        return change(current, target, reason, true, now);
    }

    private LeadStageHistory change(
            Stage current, Stage target, Optional<String> reason, boolean correction, Instant now) {
        Optional<String> kept = Optional.empty();
        if (target.isOpen()) {
            closedAt = null;
            closedReason = null;
        } else {
            kept = Optional.of(reason.orElseThrow(
                    () -> new CrmException(ErrorCode.VALIDATION_FAILED, "Closing a lead needs a reason")));
            closedAt = now;
            closedReason = kept.get();
        }
        stageId = target.id();
        return new LeadStageHistory(
                getId(), Optional.of(current.id()), target.id(), getAmount(), kept, correction, now);
    }

    /**
     * Winning (docs/domain-model.md, "Winning"): from any open stage to Won, with the agreed amount excluding
     * GST, which needs no quote. The lead is closed afterwards; its project is written by the caller.
     */
    LeadStageHistory win(LeadPipeline pipeline, BigDecimal agreedAmount, Instant now) {
        return win(pipeline, agreedAmount, Optional.empty(), now);
    }

    /** Winning with a note for the stage history, e.g. that the customer accepted a quote online. */
    LeadStageHistory win(LeadPipeline pipeline, BigDecimal agreedAmount, Optional<String> note, Instant now) {
        requireOpen();
        Stage current = pipeline.stage(stageId);
        Stage won = pipeline.won();
        amount = agreedAmount;
        stageId = won.id();
        closedAt = now;
        closedReason = null;
        return new LeadStageHistory(getId(), Optional.of(current.id()), won.id(), getAmount(), note, false, now);
    }

    /** What the project of this won lead takes over: the job, the amount and the owner with their team. */
    WonLead wonLead(String projectName, Optional<LocalDate> dueDate, Optional<UUID> ownerTeamId) {
        return new WonLead(
                getId(),
                customerId,
                projectName,
                Optional.ofNullable(enquiryTypeId),
                Optional.ofNullable(description),
                Optional.ofNullable(siteAddress),
                amount,
                dueDate,
                getOwnerId().orElseThrow(),
                ownerTeamId);
    }

    /** A new owner with their team; only an open lead is handed over. */
    void handOver(UUID newOwner, Optional<UUID> newTeam) {
        requireOpen();
        if (getOwnerId().equals(Optional.of(newOwner))) {
            throw new CrmException(ErrorCode.CONFLICT, "The lead already belongs to this member");
        }
        assignOwner(newOwner, newTeam);
    }

    /** Soft delete. A won lead stays, because its project exists. */
    void delete(LeadPipeline pipeline, Instant now) {
        if (pipeline.stage(stageId).is(LeadOutcome.WON)) {
            throw new CrmException(ErrorCode.LEAD_WON);
        }
        markDeleted(now);
    }

    boolean isPrivacyNoticePending() {
        return privacyNoticeStatus == PrivacyNoticeStatus.PENDING;
    }

    /**
     * A quote on the lead sets its amount to the quote's total excluding GST, the latest quote winning
     * (docs/domain-model.md, "Quotes"). When the lead is still before the first stage that needs a quote,
     * it moves there; the returned history row records that move.
     */
    Optional<LeadStageHistory> takeQuote(LeadPipeline pipeline, BigDecimal totalExclGst, Instant now) {
        requireOpen();
        amount = totalExclGst;
        Stage current = pipeline.stage(stageId);
        return pipeline.firstNeedingQuote()
                .filter(quoted -> quoted.position() > current.position())
                .map(quoted -> change(current, quoted, Optional.empty(), false, now));
    }

    private void requireQuoteFor(Stage target) {
        if ((target.needsQuote() || target.is(LeadOutcome.LOST)) && !hasQuote()) {
            throw new CrmException(ErrorCode.QUOTE_REQUIRED);
        }
    }

    private void requireOpen() {
        if (isClosed()) {
            throw new CrmException(ErrorCode.LEAD_CLOSED);
        }
    }

    private void writeJob(LeadJob job) {
        name = job.name();
        enquiryTypeId = job.enquiryTypeId().orElse(null);
        description = job.description().orElse(null);
        siteAddress = job.siteAddress().orElse(null);
        wantedDate = job.wantedDate().orElse(null);
        expectedCloseDate = job.expectedCloseDate().orElse(null);
    }

    boolean isClosed() {
        return closedAt != null;
    }

    /** Only a quote sets the amount, so a lead with an amount has a quote. */
    boolean hasQuote() {
        return amount != null;
    }

    String getName() {
        return name;
    }

    UUID getCustomerId() {
        return customerId;
    }

    UUID getStageId() {
        return stageId;
    }

    Optional<UUID> getEnquiryTypeId() {
        return Optional.ofNullable(enquiryTypeId);
    }

    Optional<BigDecimal> getAmount() {
        return Optional.ofNullable(amount);
    }
}
