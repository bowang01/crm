package nz.co.fernwork.crm.sales.customer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import nz.co.fernwork.crm.shared.persistence.OwnedEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * Somebody the business knows: always one person, company name is a detail. Without an owner the
 * customer is Enquiry only and has no status; with an owner it always has one. The source never
 * changes after creation (docs/domain-model.md, "Customers").
 */
@Entity
@Table(name = "customers")
public class Customer extends OwnedEntity {

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "company_name", length = 200)
    private String companyName;

    @Column(name = "job_title", length = 100)
    private String jobTitle;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "email", length = 256)
    private String email;

    @Column(name = "address_line1", length = 200)
    private String addressLine1;

    @Column(name = "address_line2", length = 200)
    private String addressLine2;

    @Column(name = "suburb", length = 100)
    private String suburb;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "postcode", length = 10)
    private String postcode;

    @Column(name = "country_code", nullable = false, length = 2)
    private String countryCode;

    @Column(name = "stage_id")
    private UUID stageId;

    @Column(name = "enquiry_type_id")
    private UUID enquiryTypeId;

    @Column(name = "source_id", updatable = false)
    private UUID sourceId;

    @Column(name = "source_detail", length = 300, updatable = false)
    private String sourceDetail;

    @Enumerated(EnumType.STRING)
    @Column(name = "privacy_notice_status", nullable = false, length = 30)
    private PrivacyNoticeStatus privacyNoticeStatus;

    @Column(name = "privacy_notified_at")
    private Instant privacyNotifiedAt;

    @Column(name = "remark")
    private String remark;

    @Enumerated(EnumType.STRING)
    @Column(name = "email_consent", length = 30)
    private MarketingConsent emailConsent;

    @Enumerated(EnumType.STRING)
    @Column(name = "sms_consent", length = 30)
    private MarketingConsent smsConsent;

    protected Customer() {}

    /**
     * A customer added by hand. Data from a third-party source needs a privacy notice; without a source the data
     * counts as given by the person.
     */
    static Customer create(
            CustomerDetails details, Optional<UUID> sourceId, Optional<String> sourceDetail, boolean thirdPartySource) {
        Customer customer = new Customer();
        customer.countryCode = "NZ";
        customer.sourceId = sourceId.orElse(null);
        customer.sourceDetail = sourceDetail.orElse(null);
        customer.privacyNoticeStatus =
                thirdPartySource ? PrivacyNoticeStatus.PENDING : PrivacyNoticeStatus.NOT_REQUIRED;
        customer.change(details);
        return customer;
    }

    /** The first owner makes an Enquiry only customer a customer, with the tenant's "new customer" status. */
    void takeFirstOwner(UUID owner, Optional<UUID> team, UUID newCustomerStageId) {
        if (getOwnerId().isPresent()) {
            throw new CrmException(ErrorCode.CONFLICT, "The customer already has an owner");
        }
        assignOwner(owner, team);
        stageId = newCustomerStageId;
    }

    void change(CustomerDetails details) {
        name = details.name();
        companyName = details.companyName().orElse(null);
        jobTitle = details.jobTitle().orElse(null);
        phone = details.phone().orElse(null);
        email = details.email().orElse(null);
        addressLine1 = details.addressLine1().orElse(null);
        addressLine2 = details.addressLine2().orElse(null);
        suburb = details.suburb().orElse(null);
        city = details.city().orElse(null);
        postcode = details.postcode().orElse(null);
        enquiryTypeId = details.enquiryTypeId().orElse(null);
        remark = details.remark().orElse(null);
    }

    /**
     * One of its leads was won: the customer gets the tenant's "won customer" status. A customer with a
     * lead always has an owner, so it is never Enquiry only here.
     */
    void leadWon(UUID wonCustomerStageId) {
        moveToStage(wonCustomerStageId);
    }

    /** A status chosen by hand. Enquiry only customers have none until they get an owner. */
    void moveToStage(UUID newStageId) {
        if (getOwnerId().isEmpty()) {
            throw new CrmException(ErrorCode.CONFLICT, "An Enquiry only customer has no status");
        }
        stageId = newStageId;
    }

    /**
     * A new lead for this known person (docs/domain-model.md, "Customers"). An Enquiry only customer
     * becomes a customer with the lead's owner and the "new customer" status. The customer keeps its
     * details; only an empty company name is filled from the lead. New data from a third-party source makes
     * the privacy notice pending again, even when the person was told before.
     */
    void takeNewLead(
            UUID leadOwner,
            Optional<UUID> leadTeam,
            Optional<String> leadCompanyName,
            boolean thirdPartySource,
            Supplier<UUID> newCustomerStageId) {
        if (isEnquiryOnly()) {
            takeFirstOwner(leadOwner, leadTeam, newCustomerStageId.get());
        }
        if (companyName == null) {
            companyName = leadCompanyName.orElse(null);
        }
        if (thirdPartySource) {
            privacyNoticeStatus = PrivacyNoticeStatus.PENDING;
        }
    }

    /** The person's details as a new lead copies them. */
    LeadPerson person() {
        return new LeadPerson(
                name,
                Optional.ofNullable(companyName),
                Optional.ofNullable(jobTitle),
                Optional.ofNullable(phone),
                Optional.ofNullable(email));
    }

    boolean isPrivacyNoticePending() {
        return privacyNoticeStatus == PrivacyNoticeStatus.PENDING;
    }

    /** The person has been told; the caller marks their pending leads too. */
    void markPrivacyNotified(Instant now) {
        if (privacyNoticeStatus != PrivacyNoticeStatus.PENDING) {
            throw new CrmException(ErrorCode.CONFLICT, "No privacy notice is pending");
        }
        privacyNoticeStatus = PrivacyNoticeStatus.NOTIFIED;
        privacyNotifiedAt = now;
    }

    /**
     * A new owner with their team. Owner and team always move together; an Enquiry only customer takes its
     * first owner through {@link #takeFirstOwner} instead.
     */
    void handOver(UUID newOwner, Optional<UUID> newTeam) {
        if (getOwnerId().isEmpty()) {
            throw new CrmException(ErrorCode.CONFLICT, "An Enquiry only customer gets its first owner instead");
        }
        if (getOwnerId().equals(Optional.of(newOwner))) {
            throw new CrmException(ErrorCode.CONFLICT, "The customer already belongs to this member");
        }
        assignOwner(newOwner, newTeam);
    }

    /**
     * Soft delete. Refused while the customer has open leads or unfinished projects, also those of
     * colleagues; the caller counts them with the customer locked.
     */
    void delete(boolean hasOpenWork, Instant now) {
        if (hasOpenWork) {
            throw new CrmException(ErrorCode.CUSTOMER_HAS_OPEN_WORK);
        }
        markDeleted(now);
    }

    /** What the person says now about marketing on one channel. False when that was already recorded. */
    boolean recordConsent(MarketingChannel channel, MarketingConsent consent) {
        if (consentFor(channel).equals(Optional.of(consent))) {
            return false;
        }
        if (channel == MarketingChannel.EMAIL) {
            emailConsent = consent;
        } else {
            smsConsent = consent;
        }
        return true;
    }

    /**
     * Consent ticked on the website form. It only counts for somebody never asked: anyone can send the form
     * with another person's address, so it never undoes an unsubscribe.
     */
    boolean consentFromForm(MarketingChannel channel) {
        return consentFor(channel).isEmpty() && recordConsent(channel, MarketingConsent.SUBSCRIBED);
    }

    Optional<MarketingConsent> consentFor(MarketingChannel channel) {
        return Optional.ofNullable(channel == MarketingChannel.EMAIL ? emailConsent : smsConsent);
    }

    boolean isEnquiryOnly() {
        return getOwnerId().isEmpty();
    }

    Optional<UUID> getEnquiryTypeId() {
        return Optional.ofNullable(enquiryTypeId);
    }
}
