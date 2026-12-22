package nz.co.fernwork.crm.settings.spi;

import nz.co.fernwork.crm.settings.tenantsettings.TenantSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The business's choice about review requests, for work that runs without a member (docs/adr/0010-delivery-wrap-up.md). */
@Service
public class ReviewSettingsService {

    private final TenantSettingsService tenantSettingsService;

    ReviewSettingsService(TenantSettingsService tenantSettingsService) {
        this.tenantSettingsService = tenantSettingsService;
    }

    /** Whether a project that becomes Completed asks its customer for a review. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public boolean autoRequest() {
        return tenantSettingsService.reviewAutoRequest();
    }
}
