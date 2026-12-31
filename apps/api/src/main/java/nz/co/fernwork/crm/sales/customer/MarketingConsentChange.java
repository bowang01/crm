package nz.co.fernwork.crm.sales.customer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** One change of a customer's marketing consent: the proof of it. Never changed afterwards. */
@Entity
@Table(name = "marketing_consent_changes")
public class MarketingConsentChange extends BaseEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 30, updatable = false)
    private MarketingChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent", nullable = false, length = 30, updatable = false)
    private MarketingConsent consent;

    @Enumerated(EnumType.STRING)
    @Column(name = "origin", nullable = false, length = 30, updatable = false)
    private ConsentOrigin origin;

    protected MarketingConsentChange() {}

    MarketingConsentChange(UUID customerId, MarketingChannel channel, MarketingConsent consent, ConsentOrigin origin) {
        this.customerId = customerId;
        this.channel = channel;
        this.consent = consent;
        this.origin = origin;
    }
}
