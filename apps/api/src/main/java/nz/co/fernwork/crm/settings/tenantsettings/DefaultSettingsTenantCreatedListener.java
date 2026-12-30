package nz.co.fernwork.crm.settings.tenantsettings;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.enquirytype.EnquiryTypeService;
import nz.co.fernwork.crm.settings.leadsource.LeadSourceService;
import nz.co.fernwork.crm.settings.lifecyclestage.LifecycleStageService;
import nz.co.fernwork.crm.tenancy.spi.TenantCreatedListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Gives a new tenant its lifecycle stages, tenant settings, lead sources and enquiry types. */
@Component
class DefaultSettingsTenantCreatedListener implements TenantCreatedListener {

    private final LifecycleStageService lifecycleStageService;
    private final LeadSourceService leadSourceService;
    private final EnquiryTypeService enquiryTypeService;
    private final TenantSettingsRepository tenantSettingsRepository;

    DefaultSettingsTenantCreatedListener(
            LifecycleStageService lifecycleStageService,
            LeadSourceService leadSourceService,
            EnquiryTypeService enquiryTypeService,
            TenantSettingsRepository tenantSettingsRepository) {
        this.lifecycleStageService = lifecycleStageService;
        this.leadSourceService = leadSourceService;
        this.enquiryTypeService = enquiryTypeService;
        this.tenantSettingsRepository = tenantSettingsRepository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void tenantCreated(UUID tenantId) {
        LifecycleStageService.DefaultCustomerStages customerStages = lifecycleStageService.createDefaultStages();
        TenantSettings settings = tenantSettingsRepository.save(
                TenantSettings.defaults(customerStages.newCustomerStageId(), customerStages.wonCustomerStageId()));
        settings.chooseInboxLeadSource(Optional.of(leadSourceService.createDefaultSources()));
        enquiryTypeService.createDefaultTypes();
    }
}
