package nz.co.fernwork.crm.settings.tenantsettings;

import jakarta.validation.Valid;
import nz.co.fernwork.crm.settings.tenantsettings.dto.BillingSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CompanyProfileResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CustomerLifecycleSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.DeliverySettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveBillingSettingsRequest;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveCompanyProfileRequest;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveCustomerLifecycleSettingsRequest;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveDeliverySettingsRequest;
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

    @GetMapping("/profile")
    CompanyProfileResponse getCompanyProfile() {
        return tenantSettingsService.getProfile();
    }

    /** Needs the role switch "settings". Also renames the business. */
    @PutMapping("/profile")
    CompanyProfileResponse saveCompanyProfile(@Valid @RequestBody SaveCompanyProfileRequest body) {
        return tenantSettingsService.saveProfile(body);
    }

    @GetMapping("/billing")
    BillingSettingsResponse getBillingSettings() {
        return tenantSettingsService.getBilling();
    }

    /** Needs the role switch "settings". */
    @PutMapping("/billing")
    BillingSettingsResponse saveBillingSettings(@Valid @RequestBody SaveBillingSettingsRequest body) {
        return tenantSettingsService.saveBilling(body);
    }

    @GetMapping("/delivery")
    DeliverySettingsResponse getDeliverySettings() {
        return tenantSettingsService.getDelivery();
    }

    /** Needs the role switch "settings". */
    @PutMapping("/delivery")
    DeliverySettingsResponse saveDeliverySettings(@Valid @RequestBody SaveDeliverySettingsRequest body) {
        return tenantSettingsService.saveDelivery(body);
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
