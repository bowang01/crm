package nz.co.fernwork.crm.tenancy.demo;

import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.DemoTenantService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/demo")
class DemoController {

    private final DemoBusinessService demoBusinessService;
    private final DemoTenantService demoTenantService;
    private final CurrentUser currentUser;

    DemoController(
            DemoBusinessService demoBusinessService, DemoTenantService demoTenantService, CurrentUser currentUser) {
        this.demoBusinessService = demoBusinessService;
        this.demoTenantService = demoTenantService;
        this.currentUser = currentUser;
    }

    /**
     * Makes the demo business again at once, as the nightly reset does (docs/adr/0024). Only its Admin, inside it:
     * FORBIDDEN for other roles, NOT_FOUND in any other business or when the demo is off, CONFLICT while a reset runs.
     * The caller's session stays; the app loads everything again.
     */
    @PostMapping("/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetDemo() {
        CurrentMember member = currentUser.requireMember();
        if (!demoBusinessService.enabled() || !demoTenantService.isDemo(member.tenantId())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        currentUser.requireAdmin();
        if (!demoBusinessService.reset()) {
            throw new CrmException(ErrorCode.CONFLICT, "The demo business is being made again");
        }
    }
}
