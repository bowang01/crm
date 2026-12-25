package nz.co.fernwork.crm.tenancy.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.TenantContext;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.SecurityErrorHandler;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Checks the user, membership and tenant of the session against the database on every request, so
 * deactivating one of them or changing a role works at once. Then binds the tenant and the current
 * user for the rest of the request. Requests for tenant data without a tenant get TENANT_REQUIRED.
 */
class SessionMemberFilter extends OncePerRequestFilter {

    private static final String SIGN_IN_PATH = "/api/v1/auth/login";

    private final UserAccountService userAccountService;
    private final SessionService sessionService;
    private final SecurityErrorHandler securityErrorHandler;
    private final Clock clock;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = path(request);
        return path.equals("/api/v1/public/unsubscribe")
                || path.startsWith("/api/v1/public/unsubscribe/")
                || path.equals("/api/v1/public/messages/email-events")
                || path.startsWith("/api/v1/public/quotes/")
                || path.startsWith("/api/v1/public/reviews/");
    }

    SessionMemberFilter(
            UserAccountService userAccountService,
            SessionService sessionService,
            SecurityErrorHandler securityErrorHandler,
            Clock clock) {
        this.userAccountService = userAccountService;
        this.sessionService = sessionService;
        this.securityErrorHandler = securityErrorHandler;
        this.clock = clock;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // Nothing may be left from an earlier request on this thread
        TenantContext.clear();
        CurrentUser.clear();

        Optional<UUID> userId =
                HttpSessionService.userId(SecurityContextHolder.getContext().getAuthentication());
        HttpSession session = request.getSession(false);
        if (userId.isEmpty() || session == null) {
            chain.doFilter(request, response);
            return;
        }
        if (HttpSessionService.isExpired(session, clock.instant()) || !userAccountService.isActive(userId.get())) {
            session.invalidate();
            SecurityContextHolder.clearContext();
            if (path(request).equals(SIGN_IN_PATH)) {
                // Signing in again replaces the old session; no need to answer 401 first
                chain.doFilter(request, response);
            } else {
                securityErrorHandler.send(request, response, ErrorCode.UNAUTHORIZED);
            }
            return;
        }

        Optional<UUID> tenantId = HttpSessionService.tenantId(session);
        Optional<CurrentMember> member = tenantId.flatMap(id -> sessionService.currentMember(userId.get(), id));
        if (tenantId.isPresent() && member.isEmpty()) {
            session.removeAttribute(HttpSessionService.TENANT_ATTRIBUTE);
        }

        try {
            member.ifPresent(currentMember -> {
                TenantContext.bind(currentMember.tenantId());
                MDC.put("tenantId", currentMember.tenantId().toString());
            });
            CurrentUser.bind(userId.get(), member);
            if (member.isEmpty() && needsTenant(path(request))) {
                securityErrorHandler.send(request, response, ErrorCode.TENANT_REQUIRED);
                return;
            }
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            CurrentUser.clear();
            MDC.remove("tenantId");
        }
    }

    private static String path(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }

    /** Everything under /api/ works with tenant data, except signing in and choosing a tenant. */
    private static boolean needsTenant(String path) {
        return path.startsWith("/api/")
                && !path.startsWith("/api/v1/auth/")
                && !path.equals("/api/v1/session")
                && !path.startsWith("/api/v1/session/")
                // The platform area works with no tenant; PlatformService checks the platform admin (ADR 0017)
                && !path.startsWith("/api/v1/platform/");
    }
}
