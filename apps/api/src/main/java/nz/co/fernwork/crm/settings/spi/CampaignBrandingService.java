package nz.co.fernwork.crm.settings.spi;

import java.util.Optional;
import java.util.stream.Stream;
import nz.co.fernwork.crm.settings.tenantsettings.InboxAddressService;
import nz.co.fernwork.crm.settings.tenantsettings.TenantSettingsService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The business identity and inbox address for a marketing email. */
@Service
public class CampaignBrandingService {
    private final TenantSettingsService tenantSettingsService;
    private final InboxAddressService inboxAddressService;

    CampaignBrandingService(TenantSettingsService tenantSettingsService, InboxAddressService inboxAddressService) {
        this.tenantSettingsService = tenantSettingsService;
        this.inboxAddressService = inboxAddressService;
    }

    @Transactional(readOnly = true)
    public Branding current() {
        var profile = tenantSettingsService.getProfileForDocument();
        String contact = String.join(
                " · ",
                Stream.of(profile.address(), profile.phone(), profile.email(), profile.website())
                        .flatMap(Optional::stream)
                        .filter(s -> !s.isBlank())
                        .toList());
        return new Branding(profile.name(), contact, inboxAddressService.campaignReplyAddress());
    }

    public record Branding(String name, String contact, Optional<String> inboxAddress) {}
}
