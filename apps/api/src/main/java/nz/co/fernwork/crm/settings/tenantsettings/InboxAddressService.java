package nz.co.fernwork.crm.settings.tenantsettings;

import java.util.Optional;
import nz.co.fernwork.crm.settings.tenantsettings.dto.InboxAddressResponse;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Shows and replaces the random part of the business's inbox address. */
@Service
public class InboxAddressService {

    private final TenantSettingsRepository tenantSettingsRepository;
    private final CurrentUser currentUser;
    private final String inboundDomain;

    InboxAddressService(
            TenantSettingsRepository tenantSettingsRepository,
            CurrentUser currentUser,
            @Value("${crm.messaging.inbound-domain:}") String inboundDomain) {
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.currentUser = currentUser;
        this.inboundDomain = inboundDomain;
    }

    @Transactional(readOnly = true)
    public InboxAddressResponse get() {
        currentUser.requireSettingsManager();
        return response(
                tenantSettingsRepository.findCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)));
    }

    @Transactional
    public InboxAddressResponse replace() {
        currentUser.requireSettingsManager();
        TenantSettings settings =
                tenantSettingsRepository.findAndLockCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        settings.replaceInboxKey();
        tenantSettingsRepository.flush();
        return response(settings);
    }

    private InboxAddressResponse response(TenantSettings settings) {
        return new InboxAddressResponse(
                settings.getInboxKey(), inboundDomain.isBlank() ? Optional.empty() : Optional.of(inboundDomain));
    }

    @Transactional(readOnly = true)
    public Optional<String> campaignReplyAddress() {
        if (inboundDomain.isBlank()) {
            return Optional.empty();
        }
        return tenantSettingsRepository.findCurrent().map(settings -> settings.getInboxKey() + "@" + inboundDomain);
    }
}
