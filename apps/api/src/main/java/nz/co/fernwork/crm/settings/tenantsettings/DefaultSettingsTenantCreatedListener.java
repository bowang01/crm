package nz.co.fernwork.crm.settings.tenantsettings;

import java.util.UUID;
import nz.co.fernwork.crm.settings.lifecyclestage.LifecycleStageService;
import nz.co.fernwork.crm.tenancy.spi.TenantCreatedListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives a new tenant its lifecycle stages and tenant settings. */
@Component
class DefaultSettingsTenantCreatedListener implements TenantCreatedListener {

    private final LifecycleStageService lifecycleStageService;
    private final TenantSettingsRepository tenantSettingsRepository;

    DefaultSettingsTenantCreatedListener(
            LifecycleStageService lifecycleStageService, TenantSettingsRepository tenantSettingsRepository) {
        this.lifecycleStageService = lifecycleStageService;
        this.tenantSettingsRepository = tenantSettingsRepository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void tenantCreated(UUID tenantId) {
        LifecycleStageService.DefaultCustomerStages customerStages = lifecycleStageService.createDefaultStages();
        tenantSettingsRepository.save(
                TenantSettings.defaults(customerStages.newCustomerStageId(), customerStages.wonCustomerStageId()));
    }
}
