package nz.co.fernwork.crm.tenancy.auth;

import java.net.InetAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse;
import nz.co.fernwork.crm.tenancy.member.MembershipService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Who is signed in and which tenant they work in. Every step binds its tenant before the transaction. */
@Service
public class SessionService {

    private final SessionQueries sessionQueries;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final MembershipService membershipService;
    private final UserAccountService userAccountService;
    private final AuditLogService auditLogService;

    SessionService(
            SessionQueries sessionQueries,
            TenantTransactionRunner tenantTransactionRunner,
            MembershipService membershipService,
            UserAccountService userAccountService,
            AuditLogService auditLogService) {
        this.sessionQueries = sessionQueries;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.membershipService = membershipService;
        this.userAccountService = userAccountService;
        this.auditLogService = auditLogService;
    }

    List<SessionResponse.TenantOption> tenantOptions(UUID userId) {
        return tenantTransactionRunner.acrossTenants(() -> sessionQueries.findTenantOptions(userId));
    }

    /** The membership the request works with; empty when it is no longer active. */
    public Optional<CurrentMember> currentMember(UUID userId, UUID tenantId) {
        return tenantTransactionRunner.inTenant(
                tenantId, () -> sessionQueries.findActiveMember(userId).map(MemberRow::toCurrentMember));
    }

    /**
     * The active membership in the caller's transaction of the bound tenant, also one that transaction just made: for
     * the reset of the demo business, which acts as its Admin before it commits (docs/adr/0024).
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<CurrentMember> memberInThisTransaction(UUID userId) {
        return sessionQueries.findActiveMember(userId).map(MemberRow::toCurrentMember);
    }

    /**
     * Accepts an invitation (docs/adr/0022), checks for an active membership, then records the entry (last access and the LOGIN audit entry).
     * NOT_FOUND when the user may not enter, so it does not reveal whether the tenant exists.
     */
    void enterTenant(UUID userId, UUID tenantId, Optional<InetAddress> ipAddress) {
        tenantTransactionRunner.inTenant(tenantId, () -> {
            membershipService.acceptInvitation(userId);
            sessionQueries.findActiveMember(userId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
            membershipService.recordTenantEntered(userId, tenantId);
            auditLogService.recordLogin(userId, ipAddress);
            return tenantId;
        });
    }

    SessionResponse describeSession(UUID userId, Optional<UUID> tenantId) {
        return describeSession(userId, tenantId, tenantOptions(userId));
    }

    SessionResponse describeSession(UUID userId, Optional<UUID> tenantId, List<SessionResponse.TenantOption> options) {
        UserAccountService.UserSummary user =
                userAccountService.findSummary(userId).orElseThrow(() -> new CrmException(ErrorCode.UNAUTHORIZED));
        Optional<SessionResponse.CurrentTenant> current = tenantId.flatMap(id -> tenantTransactionRunner.inTenant(
                id, () -> sessionQueries.findActiveMember(userId).map(MemberRow::toCurrentTenant)));
        return new SessionResponse(
                new SessionResponse.User(user.id(), user.displayName(), user.email(), user.platformAdmin()),
                current,
                options);
    }
}
