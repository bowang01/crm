package nz.co.fernwork.crm.campaigns.campaign;

import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerMarketingService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import nz.co.fernwork.crm.tenancy.spi.TenantWorkService;
import org.springframework.stereotype.Service;

@Service
class CampaignUnsubscribeService {
    private final CampaignRecipientLookup campaignRecipientLookup;
    private final TenantWorkService tenantWorkService;
    private final TenantProfileService tenantProfileService;
    private final CustomerMarketingService customerMarketingService;

    CampaignUnsubscribeService(
            CampaignRecipientLookup campaignRecipientLookup,
            TenantWorkService tenantWorkService,
            TenantProfileService tenantProfileService,
            CustomerMarketingService customerMarketingService) {
        this.campaignRecipientLookup = campaignRecipientLookup;
        this.tenantWorkService = tenantWorkService;
        this.tenantProfileService = tenantProfileService;
        this.customerMarketingService = customerMarketingService;
    }

    String business(UUID token) {
        var target = campaignRecipientLookup.byToken(token).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return tenantWorkService.inTenant(
                target.tenantId(), () -> tenantProfileService.current().name());
    }

    void unsubscribe(UUID token) {
        var target = campaignRecipientLookup.byToken(token).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        tenantWorkService.inTenant(target.tenantId(), () -> {
            customerMarketingService.unsubscribe(target.customerId(), false);
            return null;
        });
    }
}
