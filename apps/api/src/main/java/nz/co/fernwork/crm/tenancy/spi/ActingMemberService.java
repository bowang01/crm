package nz.co.fernwork.crm.tenancy.spi;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.tenancy.auth.SessionService;
import org.springframework.stereotype.Service;

/**
 * Runs work that a customer started on a public page as an active member of the business, so the rules
 * written for members (scope, locks, listeners) apply unchanged (docs/adr/0010-delivery-wrap-up.md). Used only by
 * the reviewed entry points ArchitectureTests lists: the public quote answer (the owner of the quote's lead), the
 * review request job, and automatic pool assignment (the member the source assigns to, docs/adr/0011). The work runs
 * in its own new transaction for the tenant.
 */
@Service
public class ActingMemberService {

    private final SessionService sessionService;
    private final TenantTransactionRunner tenantTransactionRunner;

    ActingMemberService(SessionService sessionService, TenantTransactionRunner tenantTransactionRunner) {
        this.sessionService = sessionService;
        this.tenantTransactionRunner = tenantTransactionRunner;
    }

    /**
     * The work must flush what it writes before it returns: the member is unbound again before the commit, so a
     * flush at commit would run without a user.
     *
     * <p>Empty, and the work not run, when the user is not an active member of the tenant any more. */
    public <T> Optional<T> runAs(UUID tenantId, UUID userId, Supplier<T> work) {
        Optional<CurrentMember> member = sessionService.currentMember(userId, tenantId);
        if (member.isEmpty()) {
            return Optional.empty();
        }
        return tenantTransactionRunner.inTenant(tenantId, () -> {
            CurrentUser.bind(userId, member);
            try {
                return Optional.ofNullable(work.get());
            } finally {
                CurrentUser.clear();
            }
        });
    }
}
