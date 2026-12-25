package nz.co.fernwork.crm.tenancy.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.ClientAddress;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.auth.dto.AccountSetupRequest;
import nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse;
import nz.co.fernwork.crm.tenancy.auth.dto.SignInRequest;
import nz.co.fernwork.crm.tenancy.platform.PlatformAuditService;
import nz.co.fernwork.crm.tenancy.user.AccountSetupService;
import nz.co.fernwork.crm.tenancy.user.PasswordSignInService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final PasswordSignInService passwordSignInService;
    private final SessionService sessionService;
    private final HttpSessionService httpSessionService;
    private final AccountSetupService accountSetupService;
    private final UserAccountService userAccountService;
    private final PlatformAuditService platformAuditService;

    AuthController(
            PasswordSignInService passwordSignInService,
            SessionService sessionService,
            HttpSessionService httpSessionService,
            AccountSetupService accountSetupService,
            UserAccountService userAccountService,
            PlatformAuditService platformAuditService) {
        this.passwordSignInService = passwordSignInService;
        this.sessionService = sessionService;
        this.httpSessionService = httpSessionService;
        this.accountSetupService = accountSetupService;
        this.userAccountService = userAccountService;
        this.platformAuditService = platformAuditService;
    }

    /**
     * Signs in with email and password. With one active membership the tenant is entered at once;
     * with several the user chooses one next. Every failure answers INVALID_CREDENTIALS.
     */
    @PostMapping("/login")
    SessionResponse login(
            @Valid @RequestBody SignInRequest body, HttpServletRequest request, HttpServletResponse response) {
        UUID userId = passwordSignInService
                .verifyCredentials(body.email(), body.password())
                .orElseThrow(() -> new CrmException(ErrorCode.INVALID_CREDENTIALS));
        httpSessionService.signIn(userId, request, response);
        if (userAccountService.isPlatformAdmin(userId)) {
            platformAuditService.recordLogin(userId, ClientAddress.of(request));
        }

        Optional<UUID> tenantId = Optional.empty();
        List<SessionResponse.TenantOption> options = sessionService.tenantOptions(userId);
        if (options.size() == 1) {
            UUID onlyTenant = options.getFirst().id();
            sessionService.enterTenant(userId, onlyTenant, ClientAddress.of(request));
            httpSessionService.enterTenant(onlyTenant, request, response);
            tenantId = Optional.of(onlyTenant);
        }
        return sessionService.describeSession(userId, tenantId, options);
    }

    /**
     * Chooses the first password with a one-time set-up link (docs/adr/0017); the user signs in next. The token
     * travels in the body, never in a URL. SETUP_LINK_INVALID when the link is unknown, used, replaced or expired.
     */
    @PostMapping("/account-setup")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setUpAccount(@Valid @RequestBody AccountSetupRequest body, HttpServletRequest request) {
        UUID userId = accountSetupService.setUp(body.token(), body.password());
        platformAuditService.recordAccountSetUp(userId, ClientAddress.of(request));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        httpSessionService.signOut(request, response);
    }
}
