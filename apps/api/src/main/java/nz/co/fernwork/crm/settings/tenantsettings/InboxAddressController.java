package nz.co.fernwork.crm.settings.tenantsettings;

import nz.co.fernwork.crm.settings.tenantsettings.dto.InboxAddressResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The inbox address of the business (docs/adr/0007-email-sms-and-inbox.md); needs the role switch "settings". */
@RestController
@RequestMapping("/api/v1/settings/inbox-address")
class InboxAddressController {

    private final InboxAddressService inboxAddressService;

    InboxAddressController(InboxAddressService inboxAddressService) {
        this.inboxAddressService = inboxAddressService;
    }

    @GetMapping
    InboxAddressResponse getInboxAddress() {
        return inboxAddressService.get();
    }

    /** A new random part: the old address stops working at once. */
    @PostMapping("/replace")
    InboxAddressResponse replaceInboxAddress() {
        return inboxAddressService.replace();
    }
}
