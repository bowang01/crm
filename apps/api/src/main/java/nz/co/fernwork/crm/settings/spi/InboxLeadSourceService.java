package nz.co.fernwork.crm.settings.spi;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.tenantsettings.InboxAddressService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The source "Convert to lead" in the inbox starts with (docs/adr/0018). */
@Service
public class InboxLeadSourceService {

    private final InboxAddressService inboxAddressService;

    InboxLeadSourceService(InboxAddressService inboxAddressService) {
        this.inboxAddressService = inboxAddressService;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> current() {
        return inboxAddressService.inboxLeadSource();
    }
}
