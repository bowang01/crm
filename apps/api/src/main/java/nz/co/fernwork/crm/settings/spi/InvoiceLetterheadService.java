package nz.co.fernwork.crm.settings.spi;

import java.util.Optional;
import java.util.function.Predicate;
import nz.co.fernwork.crm.settings.tenantsettings.TenantSettingsService;
import nz.co.fernwork.crm.settings.tenantsettings.dto.BillingSettingsResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.CompanyProfileResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What an invoice made in the CRM shows about the business, and its numbers (docs/adr/0014). */
@Service
public class InvoiceLetterheadService {

    private final TenantSettingsService tenantSettingsService;

    InvoiceLetterheadService(TenantSettingsService tenantSettingsService) {
        this.tenantSettingsService = tenantSettingsService;
    }

    @Transactional(readOnly = true)
    public InvoiceLetterhead current() {
        CompanyProfileResponse profile = tenantSettingsService.getProfileForDocument();
        BillingSettingsResponse billing = tenantSettingsService.getBillingForDocument();
        return new InvoiceLetterhead(
                profile.name(),
                profile.legalName(),
                profile.nzbn(),
                profile.gstRegistered(),
                profile.gstNumber(),
                profile.address(),
                profile.phone(),
                profile.email(),
                profile.website(),
                profile.bankAccount(),
                billing.invoiceNote(),
                profile.currency());
    }

    /**
     * The business as it goes on an invoice that is approved now, with its row locked: the last lock of the
     * transaction. Nothing may have loaded the row before, or two approvals at the same moment would conflict.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public InvoiceLetterhead lockCurrent() {
        tenantSettingsService.lockForInvoice();
        return current();
    }

    @Transactional(readOnly = true)
    public boolean gstRegistered() {
        return tenantSettingsService.gstRegistered();
    }

    /**
     * Takes the next free invoice number with the tenant_settings row locked, the last lock of the transaction
     * (docs/architecture.md). inUse tells whether a number was already given.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public String takeNumber(Predicate<String> inUse) {
        return tenantSettingsService.takeInvoiceNumber(inUse);
    }

    /** The business on an invoice; currency is the ISO code amounts are shown in. */
    public record InvoiceLetterhead(
            String name,
            Optional<String> legalName,
            Optional<String> nzbn,
            boolean gstRegistered,
            Optional<String> gstNumber,
            Optional<String> address,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> website,
            Optional<String> bankAccount,
            Optional<String> note,
            String currency) {}
}
