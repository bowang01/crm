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
import nz.co.fernwork.crm.shared.web.PublicPageRateLimiter;
import nz.co.fernwork.crm.tenancy.auth.dto.AccountSetupRequest;
import nz.co.fernwork.crm.tenancy.auth.dto.DemoResponse;
import nz.co.fernwork.crm.tenancy.auth.dto.DemoSignInRequest;
import nz.co.fernwork.crm.tenancy.auth.dto.NewPasswordRequest;
import nz.co.fernwork.crm.tenancy.auth.dto.PasswordResetRequest;
import nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse;
import nz.co.fernwork.crm.tenancy.auth.dto.SignInRequest;
import nz.co.fernwork.crm.tenancy.demo.DemoBusinessService;
import nz.co.fernwork.crm.tenancy.platform.PlatformAuditService;
import nz.co.fernwork.crm.tenancy.user.AccountSetupService;
import nz.co.fernwork.crm.tenancy.user.PasswordResetMailer;
import nz.co.fernwork.crm.tenancy.user.PasswordResetService;
import nz.co.fernwork.crm.tenancy.user.PasswordSignInService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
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
    private final PasswordResetService passwordResetService;
    private final PasswordResetMailer passwordResetMailer;
    private final PublicPageRateLimiter rateLimiter;
    private final DemoBusinessService demoBusinessService;

    AuthController(
            PasswordSignInService passwordSignInService,
            SessionService sessionService,
            HttpSessionService httpSessionService,
            AccountSetupService accountSetupService,
            UserAccountService userAccountService,
            PlatformAuditService platformAuditService,
            PasswordResetService passwordResetService,
            PasswordResetMailer passwordResetMailer,
            PublicPageRateLimiter rateLimiter,
            DemoBusinessService demoBusinessService) {
        this.demoBusinessService = demoBusinessService;
        this.passwordResetService = passwordResetService;
        this.passwordResetMailer = passwordResetMailer;
        this.rateLimiter = rateLimiter;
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

    /**
     * Asks for a password reset link (docs/adr/0023). Always 204, whether the email has an account or not; an
     * account gets at most one link a minute. TOO_MANY_REQUESTS for too many requests from one address.
     */
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void requestPasswordReset(@Valid @RequestBody PasswordResetRequest body, HttpServletRequest request) {
        rateLimiter.hitPasswordReset(request.getRemoteAddr());
        // The transaction has committed: only now the email goes out
        passwordResetService.requestReset(body.email()).ifPresent(passwordResetMailer::send);
    }

    /**
     * Chooses a new password with a reset link; every session of the account ends, so the person signs in next.
     * RESET_LINK_INVALID when the link is unknown, used, replaced or expired.
     */
    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void resetPassword(@Valid @RequestBody NewPasswordRequest body, HttpServletRequest request) {
        UUID userId = passwordResetService.reset(body.token(), body.password());
        httpSessionService.endAllSessions(userId);
        platformAuditService.recordPasswordReset(userId, ClientAddress.of(request));
    }

    /** Whether the landing page offers the demo business (docs/adr/0024). No session needed. */
    @GetMapping("/demo")
    DemoResponse demo() {
        return new DemoResponse(demoBusinessService.enabled());
    }

    /**
     * Enters the demo business as its invented member with the chosen role, without a password (docs/adr/0024). A
     * session that was there is ended first. NOT_FOUND when the demo is off; TOO_MANY_REQUESTS for too many entries
     * from one address.
     */
    @PostMapping("/demo")
    SessionResponse enterDemo(
            @Valid @RequestBody DemoSignInRequest body, HttpServletRequest request, HttpServletResponse response) {
        rateLimiter.hitDemoSignIn(request.getRemoteAddr());
        DemoBusinessService.DemoAccount account =
                demoBusinessService.account(body.role()).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        httpSessionService.signIn(account.userId(), request, response);
        sessionService.enterTenant(account.userId(), account.tenantId(), ClientAddress.of(request));
        httpSessionService.enterTenant(account.tenantId(), request, response);
        return sessionService.describeSession(account.userId(), Optional.of(account.tenantId()));
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        httpSessionService.signOut(request, response);
    }
}
