package nz.co.fernwork.crm.settings.tenantsettings;

import java.util.Optional;
import nz.co.fernwork.crm.settings.enquirytype.EnquiryTypeService;
import nz.co.fernwork.crm.settings.leadsource.LeadSourceService;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CompanyProfileResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveCompanyProfileRequest;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.tenancy.spi.DemoData;
import nz.co.fernwork.crm.tenancy.spi.DemoDataListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The demo business's company details (docs/adr/0024), so quotes and invoices show GST and a letterhead, and the ids
 * of its default lead sources and enquiry types for the modules after it. Every detail is invented: the addresses are
 * under example, the phone number starts with 0 after the area code, which no number does, and the GST number is
 * above the range of real ones.
 */
@Component
@Order(10)
class SettingsDemoDataListener implements DemoDataListener {

    private final TenantSettingsService tenantSettingsService;
    private final LeadSourceService leadSourceService;
    private final EnquiryTypeService enquiryTypeService;

    SettingsDemoDataListener(
            TenantSettingsService tenantSettingsService,
            LeadSourceService leadSourceService,
            EnquiryTypeService enquiryTypeService) {
        this.tenantSettingsService = tenantSettingsService;
        this.leadSourceService = leadSourceService;
        this.enquiryTypeService = enquiryTypeService;
    }

    @Override
    public void makeDemoData(DemoData data) {
        CompanyProfileResponse profile = tenantSettingsService.getProfile();
        tenantSettingsService.saveProfile(new SaveCompanyProfileRequest(
                profile.name(),
                Optional.of(profile.name() + " Limited"),
                Optional.empty(),
                true,
                Optional.of("999-999-999"),
                Optional.of("1 Example Street, Hamilton 3200"),
                Optional.of("07 000 0000"),
                Optional.of("hello@demo.example.com"),
                Optional.empty(),
                Optional.empty(),
                profile.version()));
        PageParams all = new PageParams(1, 100);
        leadSourceService.list(Optional.of(true), all).items().forEach(source -> {
            data.add(DemoData.SOURCE + source.name(), source.id());
            data.add(DemoData.SOURCES, source.id());
        });
        enquiryTypeService
                .list(Optional.of(true), all)
                .items()
                .forEach(type -> data.add(DemoData.ENQUIRY_TYPE + type.name(), type.id()));
    }
}
