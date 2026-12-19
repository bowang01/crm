package nz.co.fernwork.crm.tenancy.devdata;

import nz.co.fernwork.crm.tenancy.devdata.dto.DevAccountsResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Local development only: the accounts for quick sign-in. Empty unless the development seed password is set. */
@RestController
@RequestMapping("/api/v1/dev")
class DevAccountController {

    private final DevAccountService devAccountService;

    DevAccountController(DevAccountService devAccountService) {
        this.devAccountService = devAccountService;
    }

    @GetMapping("/accounts")
    DevAccountsResponse listDevAccounts() {
        return devAccountService.accounts();
    }
}
