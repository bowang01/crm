package nz.co.fernwork.crm.settings.tenantsettings;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.leadsource.LeadSourceService;
import nz.co.fernwork.crm.settings.tenantsettings.dto.InboxAddressResponse;
import nz.co.fernwork.crm.settings.tenantsettings.dto.SaveInboxLeadSourceRequest;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Shows and replaces the random part of the business's inbox address. */
@Service
public class InboxAddressService {

    private final TenantSettingsRepository tenantSettingsRepository;
    private final LeadSourceService leadSourceService;
    private final CurrentUser currentUser;
    private final String inboundDomain;

    InboxAddressService(
            TenantSettingsRepository tenantSettingsRepository,
            LeadSourceService leadSourceService,
            CurrentUser currentUser,
            @Value("${crm.messaging.inbound-domain:}") String inboundDomain) {
        this.tenantSettingsRepository = tenantSettingsRepository;
        this.leadSourceService = leadSourceService;
        this.currentUser = currentUser;
        this.inboundDomain = inboundDomain;
    }

    @Transactional(readOnly = true)
    public InboxAddressResponse get() {
        currentUser.require(Permission.MANAGE_SETTINGS);
        return response(
                tenantSettingsRepository.findCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)));
    }

    @Transactional
    public InboxAddressResponse replace() {
        currentUser.require(Permission.MANAGE_SETTINGS);
        TenantSettings settings =
                tenantSettingsRepository.findAndLockCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        settings.replaceInboxKey();
        tenantSettingsRepository.flush();
        return response(settings);
    }

    /** VALIDATION_FAILED unless the source is an active MANUAL one; empty means no source is chosen. */
    @Transactional
    public InboxAddressResponse chooseLeadSource(SaveInboxLeadSourceRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        request.leadSourceId()
                .filter(id -> !leadSourceService.isActiveManual(id))
                .ifPresent(id -> {
                    throw new CrmException(ErrorCode.VALIDATION_FAILED, "Choose an active source members pick by hand");
                });
        TenantSettings settings =
                tenantSettingsRepository.findAndLockCurrent().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        settings.chooseInboxLeadSource(request.leadSourceId());
        tenantSettingsRepository.flush();
        return response(settings);
    }

    private InboxAddressResponse response(TenantSettings settings) {
        return new InboxAddressResponse(
                settings.getInboxKey(),
                inboundDomain.isBlank() ? Optional.empty() : Optional.of(inboundDomain),
                settings.getInboxLeadSourceId());
    }

    /** The source of leads made from inbox mail, for every member (no role needed). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> inboxLeadSource() {
        return tenantSettingsRepository.findCurrent().flatMap(TenantSettings::getInboxLeadSourceId);
    }

    @Transactional(readOnly = true)
    public Optional<String> campaignReplyAddress() {
        if (inboundDomain.isBlank()) {
            return Optional.empty();
        }
        return tenantSettingsRepository.findCurrent().map(settings -> settings.getInboxKey() + "@" + inboundDomain);
    }
}
