package nz.co.fernwork.crm.settings.spi;

import java.util.List;
import nz.co.fernwork.crm.settings.tenantsettings.TenantSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The checks a project checklist starts from (docs/adr/0010-delivery-wrap-up.md). */
@Service
public class ChecklistSettingsService {

    private final TenantSettingsService tenantSettingsService;

    ChecklistSettingsService(TenantSettingsService tenantSettingsService) {
        this.tenantSettingsService = tenantSettingsService;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<String> defaultItems() {
        return tenantSettingsService.defaultChecklistItems();
    }
}
