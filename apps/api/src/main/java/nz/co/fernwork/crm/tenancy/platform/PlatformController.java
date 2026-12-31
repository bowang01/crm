package nz.co.fernwork.crm.tenancy.platform;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.ClientAddress;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.platform.dto.ChangeTenantStatusRequest;
import nz.co.fernwork.crm.tenancy.platform.dto.OpenTenantRequest;
import nz.co.fernwork.crm.tenancy.platform.dto.OpenTenantResponse;
import nz.co.fernwork.crm.tenancy.platform.dto.PlatformTenantResponse;
import nz.co.fernwork.crm.tenancy.platform.dto.SetupLinkResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The platform area (docs/adr/0017): only for platform admins, who need no tenant. */
@RestController
@RequestMapping("/api/v1/platform/tenants")
class PlatformController {

    private final PlatformService platformService;

    PlatformController(PlatformService platformService) {
        this.platformService = platformService;
    }

    /** The businesses, newest first; q matches part of the name. */
    @GetMapping
    PageResponse<PlatformTenantResponse> listTenants(
            @RequestParam Optional<@Size(max = 100) String> q,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE) @Min(1) int page,
            @RequestParam(defaultValue = PageParams.DEFAULT_PAGE_SIZE) @Min(1) @Max(PageParams.MAX_PAGE_SIZE)
                    int pageSize) {
        return platformService.list(q, new PageParams(page, pageSize));
    }

    /** Opens a business with its first admin; the answer holds the set-up token when the admin needs one. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    OpenTenantResponse openTenant(@Valid @RequestBody OpenTenantRequest body, HttpServletRequest request) {
        return platformService.open(body, ClientAddress.of(request));
    }

    /** Suspends or reactivates a business; members of a suspended business cannot enter it. */
    @PutMapping("/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void changeStatus(
            @PathVariable UUID id, @Valid @RequestBody ChangeTenantStatusRequest body, HttpServletRequest request) {
        platformService.changeStatus(id, body, ClientAddress.of(request));
    }

    /** A new set-up link for an admin of the business who has not chosen a password yet. */
    @PostMapping("/{id}/admins/{userId}/setup-link")
    SetupLinkResponse newSetupLink(@PathVariable UUID id, @PathVariable UUID userId, HttpServletRequest request) {
        return new SetupLinkResponse(platformService.newSetupLink(id, userId, ClientAddress.of(request)));
    }
}
