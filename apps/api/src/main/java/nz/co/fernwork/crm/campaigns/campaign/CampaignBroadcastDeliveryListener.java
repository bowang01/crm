package nz.co.fernwork.crm.campaigns.campaign;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.BroadcastDeliveryListener;
import nz.co.fernwork.crm.sales.spi.CustomerMarketingService;
import nz.co.fernwork.crm.tenancy.spi.TenantWorkService;
import org.springframework.stereotype.Component;

@Component
class CampaignBroadcastDeliveryListener implements BroadcastDeliveryListener {
    private final CampaignRecipientLookup campaignRecipientLookup;
    private final CampaignRecipientRepository campaignRecipientRepository;
    private final TenantWorkService tenantWorkService;
    private final CustomerMarketingService customerMarketingService;
    private final Clock clock;

    CampaignBroadcastDeliveryListener(
            CampaignRecipientLookup campaignRecipientLookup,
            CampaignRecipientRepository campaignRecipientRepository,
            TenantWorkService tenantWorkService,
            CustomerMarketingService customerMarketingService,
            Clock clock) {
        this.campaignRecipientLookup = campaignRecipientLookup;
        this.campaignRecipientRepository = campaignRecipientRepository;
        this.tenantWorkService = tenantWorkService;
        this.customerMarketingService = customerMarketingService;
        this.clock = clock;
    }

    @Override
    public void onEvent(UUID recipientId, String messageId, Event event) {
        campaignRecipientLookup
                .byRecipientId(recipientId)
                .ifPresent(target -> tenantWorkService.inTenant(target.tenantId(), () -> {
                    if (event == Event.SPAM_COMPLAINT) {
                        // Match the lock order used by submission and privacy purge.
                        customerMarketingService.lockEmailContact(target.customerId());
                    }
                    campaignRecipientRepository.lock(recipientId).ifPresent(recipient -> {
                        if (event == Event.SPAM_COMPLAINT) {
                            if (recipient.complaint(messageId, clock.instant())) {
                                customerMarketingService.unsubscribe(target.customerId(), true);
                            }
                        } else {
                            recipient.delivery(
                                    messageId,
                                    event == Event.DELIVERED
                                            ? CampaignRecipientStatus.DELIVERED
                                            : CampaignRecipientStatus.BOUNCED,
                                    clock.instant());
                        }
                    });
                    return null;
                }));
    }
}
