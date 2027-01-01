package nz.co.fernwork.crm.tenancy.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import nz.co.fernwork.crm.shared.persistence.TenantContext;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.SecurityErrorHandler;
import nz.co.fernwork.crm.tenancy.spi.DemoTenantService;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Answers DEMO_RESTRICTED to what the demo business does not allow (DemoRestrictions, docs/adr/0024). Runs after
 * SessionMemberFilter, which has bound the tenant of the session.
 */
class DemoRestrictionFilter extends OncePerRequestFilter {

    private final DemoTenantService demoTenantService;
    private final SecurityErrorHandler securityErrorHandler;

    DemoRestrictionFilter(DemoTenantService demoTenantService, SecurityErrorHandler securityErrorHandler) {
        this.demoTenantService = demoTenantService;
        this.securityErrorHandler = securityErrorHandler;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean refused = DemoRestrictions.refuses(request.getMethod(), path)
                && TenantContext.currentTenant()
                        .filter(demoTenantService::isDemo)
                        .isPresent();
        if (refused) {
            securityErrorHandler.send(request, response, ErrorCode.DEMO_RESTRICTED);
            return;
        }
        chain.doFilter(request, response);
    }
}
