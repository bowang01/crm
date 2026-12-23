package nz.co.fernwork.crm.pool;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * An enquiry that arrived through a website form or platform and that nobody has taken yet (docs/domain-model.md,
 * "Pool"). It holds only what was sent. Taking it into a lead or discarding it is final.
 */
@Entity
@Table(name = "pool_enquiries")
public class PoolEnquiry extends BaseEntity {

    @Column(name = "source_id", nullable = false, updatable = false)
    private UUID sourceId;

    @Column(name = "source_detail", length = 300, updatable = false)
    private String sourceDetail;

    @Column(name = "enquiry_type_id", updatable = false)
    private UUID enquiryTypeId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "company_name", length = 200)
    private String companyName;

    @Column(name = "phone", length = 30)
    private String phone;

    @Column(name = "email", length = 256)
    private String email;

    @Column(name = "message")
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "privacy_notice_status", nullable = false, length = 30)
    private PoolPrivacyNotice privacyNoticeStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private PoolEnquiryStatus status;

    @Column(name = "lead_id")
    private UUID leadId;

    @Column(name = "handled_at")
    private Instant handledAt;

    @Column(name = "handled_by_id")
    private UUID handledById;

    @Column(name = "consent_email", nullable = false, updatable = false)
    private boolean consentEmail;

    @Column(name = "consent_sms", nullable = false, updatable = false)
    private boolean consentSms;

    /** The shared-inbox conversation of platform mail; null for website forms. */
    @Column(name = "conversation_id", updatable = false)
    private UUID conversationId;

    /** The platform's id of the lead (docs/adr/0013-lead-ad-intake.md); null for website forms and mail. */
    @Column(name = "external_id", length = 100, updatable = false)
    private String externalId;

    protected PoolEnquiry() {}

    /** The details of what was sent, already trimmed and cut to length; empty values are null. */
    record Received(
            UUID sourceId,
            String sourceDetail,
            UUID enquiryTypeId,
            String name,
            String companyName,
            String phone,
            String email,
            String message,
            PoolPrivacyNotice privacyNotice,
            boolean consentEmail,
            boolean consentSms,
            UUID conversationId,
            String externalId) {}

    PoolEnquiry(Received received) {
        if (received.email() == null && received.phone() == null) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An enquiry needs an email or a phone");
        }
        this.sourceId = received.sourceId();
        this.sourceDetail = received.sourceDetail();
        this.enquiryTypeId = received.enquiryTypeId();
        this.name = received.name();
        this.companyName = received.companyName();
        this.phone = received.phone();
        this.email = received.email();
        this.message = received.message();
        this.privacyNoticeStatus = received.privacyNotice();
        this.status = PoolEnquiryStatus.OPEN;
        this.consentEmail = received.consentEmail() && received.email() != null;
        this.consentSms = received.consentSms() && received.phone() != null;
        this.conversationId = received.conversationId();
        this.externalId = received.externalId();
    }

    UUID getSourceId() {
        return sourceId;
    }

    Optional<UUID> getConversationId() {
        return Optional.ofNullable(conversationId);
    }

    boolean isConsentEmail() {
        return consentEmail;
    }

    boolean isConsentSms() {
        return consentSms;
    }

    PoolEnquiryStatus getStatus() {
        return status;
    }

    Optional<UUID> getLeadId() {
        return Optional.ofNullable(leadId);
    }

    /** A member took it into a lead. Only an open enquiry can be taken; somebody else was first otherwise. */
    void take(UUID leadId, UUID memberId, Instant now) {
        requireOpen();
        this.status = PoolEnquiryStatus.TAKEN;
        this.leadId = leadId;
        this.handledAt = now;
        this.handledById = memberId;
    }

    /** A member threw it away (spam, wrong number, duplicate). The row stays, out of the pool. */
    void discard(UUID memberId, Instant now) {
        requireOpen();
        this.status = PoolEnquiryStatus.DISCARDED;
        this.handledAt = now;
        this.handledById = memberId;
    }

    private void requireOpen() {
        if (status != PoolEnquiryStatus.OPEN) {
            throw new CrmException(ErrorCode.CONFLICT, "The enquiry was already taken or discarded");
        }
    }
}
