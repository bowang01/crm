package nz.co.fernwork.crm.settings.tenantsettings;

import jakarta.validation.Valid;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CustomerLifecycleSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveCustomerLifecycleSettingsRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tenant-settings")
class TenantSettingsController {

    private final TenantSettingsService tenantSettingsService;

    TenantSettingsController(TenantSettingsService tenantSettingsService) {
        this.tenantSettingsService = tenantSettingsService;
    }

    @GetMapping("/customer-lifecycle")
    CustomerLifecycleSettingsResponse getCustomerLifecycle() {
        return tenantSettingsService.getCustomerLifecycle();
    }

    /** Needs the role switch "settings". */
    @PutMapping("/customer-lifecycle")
    CustomerLifecycleSettingsResponse saveCustomerLifecycle(
            @Valid @RequestBody SaveCustomerLifecycleSettingsRequest body) {
        return tenantSettingsService.saveCustomerLifecycle(body);
    }
}
