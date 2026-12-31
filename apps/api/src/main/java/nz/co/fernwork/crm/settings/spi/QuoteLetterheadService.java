package nz.co.fernwork.crm.settings.spi;

import java.util.Optional;
import nz.co.fernwork.crm.settings.tenantsettings.TenantSettingsService;
import nz.co.fernwork.crm.settings.tenantsettings.dto.BillingSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CompanyProfileResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What a quote document shows about the business: its details and the quote terms, as they are now (ADR
 * 0004). No personal information about customers.
 */
@Service
public class QuoteLetterheadService {

    private final TenantSettingsService tenantSettingsService;

    QuoteLetterheadService(TenantSettingsService tenantSettingsService) {
        this.tenantSettingsService = tenantSettingsService;
    }

    @Transactional(readOnly = true)
    public Letterhead current() {
        CompanyProfileResponse profile = tenantSettingsService.getProfileForDocument();
        BillingSettingsResponse billing = tenantSettingsService.getBillingForDocument();
        return new Letterhead(
                profile.name(),
                profile.legalName(),
                profile.nzbn(),
                profile.gstNumber(),
                profile.address(),
                profile.phone(),
                profile.email(),
                profile.website(),
                profile.currency(),
                billing.quoteTerms());
    }

    /** The business on a quote; currency is the ISO code amounts are shown in. */
    public record Letterhead(
            String name,
            Optional<String> legalName,
            Optional<String> nzbn,
            Optional<String> gstNumber,
            Optional<String> address,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> website,
            String currency,
            Optional<String> quoteTerms) {}
}
