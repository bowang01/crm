package nz.co.fernwork.crm.tenancy.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse;
import nz.co.fernwork.crm.tenancy.auth.dto.SignInRequest;
import nz.co.fernwork.crm.tenancy.user.PasswordSignInService;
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

    AuthController(
            PasswordSignInService passwordSignInService,
            SessionService sessionService,
            HttpSessionService httpSessionService) {
        this.passwordSignInService = passwordSignInService;
        this.sessionService = sessionService;
        this.httpSessionService = httpSessionService;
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

        Optional<UUID> tenantId = Optional.empty();
        List<SessionResponse.TenantOption> options = sessionService.tenantOptions(userId);
        if (options.size() == 1) {
            UUID onlyTenant = options.getFirst().id();
            sessionService.enterTenant(userId, onlyTenant, HttpSessionService.clientAddress(request));
            httpSessionService.enterTenant(onlyTenant, request, response);
            tenantId = Optional.of(onlyTenant);
        }
        return sessionService.describeSession(userId, tenantId, options);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest request, HttpServletResponse response) {
        httpSessionService.signOut(request, response);
    }
}
