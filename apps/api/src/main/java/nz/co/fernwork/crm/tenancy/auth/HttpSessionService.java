package nz.co.fernwork.crm.tenancy.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.stereotype.Service;

/**
 * The server-side session behind the crm_session cookie. It holds the user id (as the Spring
 * Security principal), when the user signed in, and the current tenant id.
 */
@Service
class HttpSessionService {

    static final String TENANT_ATTRIBUTE = "crm.tenantId";
    static final String SIGNED_IN_AT_ATTRIBUTE = "crm.signedInAt";

    /** A session ends 8 hours after sign-in, however active it is. */
    static final Duration MAX_AGE = Duration.ofHours(8);

    private final SecurityContextRepository securityContextRepository;
    private final CsrfTokenRepository csrfTokenRepository;
    private final Clock clock;

    HttpSessionService(
            SecurityContextRepository securityContextRepository, CsrfTokenRepository csrfTokenRepository, Clock clock) {
        this.securityContextRepository = securityContextRepository;
        this.csrfTokenRepository = csrfTokenRepository;
        this.clock = clock;
    }

    /**
     * Starts a new session for a user whose password was checked. A session that was already there
     * (perhaps of another user) is ended first, so nothing of it carries over.
     */
    void signIn(UUID userId, HttpServletRequest request, HttpServletResponse response) {
        Optional.ofNullable(request.getSession(false)).ifPresent(HttpSession::invalidate);
        HttpSession session = request.getSession(true);
        session.setAttribute(SIGNED_IN_AT_ATTRIBUTE, clock.millis());
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(userId.toString(), null, List.of()));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);
        renewCsrfToken(request, response);
    }

    /** Stores the tenant after the membership was checked, with a new session id. */
    void enterTenant(UUID tenantId, HttpServletRequest request, HttpServletResponse response) {
        request.getSession(true).setAttribute(TENANT_ATTRIBUTE, tenantId.toString());
        request.changeSessionId();
        renewCsrfToken(request, response);
    }

    void signOut(HttpServletRequest request, HttpServletResponse response) {
        new SecurityContextLogoutHandler()
                .logout(request, response, SecurityContextHolder.getContext().getAuthentication());
        renewCsrfToken(request, response);
    }

    /** A new XSRF-TOKEN cookie in the same response, so a token never outlives a sign-in or switch. */
    private void renewCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
    }

    static Optional<UUID> userId(Authentication authentication) {
        if (authentication instanceof UsernamePasswordAuthenticationToken token
                && token.isAuthenticated()
                && token.getPrincipal() instanceof String principal) {
            return Optional.of(UUID.fromString(principal));
        }
        return Optional.empty();
    }

    static Optional<UUID> tenantId(HttpSession session) {
        return Optional.ofNullable(session.getAttribute(TENANT_ATTRIBUTE))
                .map(Object::toString)
                .map(UUID::fromString);
    }

    /** Past 8 hours since sign-in; a session without a sign-in time counts as expired. */
    static boolean isExpired(HttpSession session, Instant now) {
        return !(session.getAttribute(SIGNED_IN_AT_ATTRIBUTE) instanceof Long signedInAt)
                || Instant.ofEpochMilli(signedInAt).plus(MAX_AGE).isBefore(now);
    }

    /** The client address for the audit log. Behind the proxies this needs forwarded headers (architecture.md). */
    static Optional<InetAddress> clientAddress(HttpServletRequest request) {
        try {
            return Optional.of(InetAddress.getByName(request.getRemoteAddr()));
        } catch (UnknownHostException e) {
            return Optional.empty();
        }
    }
}
