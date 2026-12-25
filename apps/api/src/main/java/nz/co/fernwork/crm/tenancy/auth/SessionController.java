package nz.co.fernwork.crm.tenancy.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.ClientAddress;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse;
import nz.co.fernwork.crm.tenancy.auth.dto.SwitchTenantRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/session")
class SessionController {

    private final CurrentUser currentUser;
    private final SessionService sessionService;
    private final HttpSessionService httpSessionService;

    SessionController(CurrentUser currentUser, SessionService sessionService, HttpSessionService httpSessionService) {
        this.currentUser = currentUser;
        this.sessionService = sessionService;
        this.httpSessionService = httpSessionService;
    }

    @GetMapping
    SessionResponse getSession() {
        return sessionService.describeSession(userId(), currentUser.member().map(CurrentMember::tenantId));
    }

    /** Enters another tenant. The only endpoint that takes a tenant id from the client. */
    @PutMapping("/tenant")
    SessionResponse switchTenant(
            @Valid @RequestBody SwitchTenantRequest body, HttpServletRequest request, HttpServletResponse response) {
        UUID userId = userId();
        sessionService.enterTenant(userId, body.tenantId(), ClientAddress.of(request));
        httpSessionService.enterTenant(body.tenantId(), request, response);
        return sessionService.describeSession(userId, Optional.of(body.tenantId()));
    }

    private UUID userId() {
        return currentUser.userId().orElseThrow(() -> new CrmException(ErrorCode.UNAUTHORIZED));
    }
}
