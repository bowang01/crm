package nz.co.fernwork.crm.campaigns.campaign;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

@Entity
@Table(name = "campaign_recipients")
class CampaignRecipient extends BaseEntity {
    @Column(nullable = false, updatable = false)
    private UUID campaignId;

    @Column(nullable = false, updatable = false)
    private UUID customerId;

    @Column(nullable = false, updatable = false)
    private Instant sendAt;

    @Column(updatable = false)
    private Instant anchorAt;

    @Column(nullable = false, length = 256, updatable = false)
    private String toAddress;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private CampaignRecipientStatus status = CampaignRecipientStatus.QUEUED;

    @Column(length = 60)
    private String errorCode;

    @Column(length = 100)
    private String providerMessageId;

    @Column(nullable = false, length = 40, updatable = false)
    private String unsubscribeToken;

    private Instant sentAt;
    private Instant attemptedAt;
    private Instant complainedAt;

    protected CampaignRecipient() {}

    CampaignRecipient(UUID campaignId, UUID customerId, Instant sendAt, Optional<Instant> anchor, String toAddress) {
        this.campaignId = campaignId;
        this.customerId = customerId;
        this.sendAt = sendAt;
        anchorAt = anchor.orElse(null);
        this.toAddress = toAddress;
        unsubscribeToken = UUID.randomUUID().toString();
    }

    void attempt(Instant now) {
        attemptedAt = now;
        status = CampaignRecipientStatus.SENDING;
    }

    void sent(String providerId, Instant now) {
        providerMessageId = providerId;
        sentAt = now;
        status = CampaignRecipientStatus.SENT;
    }

    void fail(String code) {
        errorCode = code;
        status = CampaignRecipientStatus.FAILED;
    }

    boolean complaint(String providerId, Instant now) {
        if (complainedAt != null || !matchesAttempt(providerId)) {
            return false;
        }
        complainedAt = now;
        return true;
    }

    private boolean matchesAttempt(String providerId) {
        return attemptedAt != null && (providerMessageId == null || providerMessageId.equals(providerId));
    }

    /** Webhook may confirm an attempt for which we never got the response. */
    void delivery(String providerId, CampaignRecipientStatus delivered, Instant now) {
        if (!matchesAttempt(providerId)
                || status == CampaignRecipientStatus.BOUNCED
                || (status == CampaignRecipientStatus.DELIVERED && delivered == CampaignRecipientStatus.DELIVERED)
                || (status == CampaignRecipientStatus.FAILED && !"DELIVERY_UNKNOWN".equals(errorCode))) {
            return;
        }
        providerMessageId = providerId;
        if (sentAt == null) {
            sentAt = now;
        }
        status = delivered;
        errorCode = delivered == CampaignRecipientStatus.BOUNCED ? "BOUNCE" : null;
    }

    UUID campaignId() {
        return campaignId;
    }

    UUID customerId() {
        return customerId;
    }

    Instant sendAt() {
        return sendAt;
    }

    String address() {
        return toAddress;
    }

    CampaignRecipientStatus status() {
        return status;
    }

    String token() {
        return unsubscribeToken;
    }

    Optional<String> errorCode() {
        return Optional.ofNullable(errorCode);
    }

    Optional<Instant> sentAt() {
        return Optional.ofNullable(sentAt);
    }

    boolean attempted() {
        return attemptedAt != null;
    }
}
