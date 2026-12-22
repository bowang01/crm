package nz.co.fernwork.crm.tenancy.member;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the memberships of the current tenant. Sprint 1 adds inviting, changing and deactivating. */
@Service
public class MembershipService {

    private final MembershipRepository membershipRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    MembershipService(MembershipRepository membershipRepository, CurrentUser currentUser, Clock clock) {
        this.membershipRepository = membershipRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Pauses or resumes automatic pool assignments to an active member
     * (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). Every member may do it for themselves; members
     * who manage members for anybody. Nothing already assigned changes.
     */
    @Transactional
    public void changeAcceptingWork(UUID userId, boolean accepting) {
        CurrentMember member = currentUser.requireMember();
        if (!userId.equals(member.userId()) && !member.mayManageMembers()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        TenantMembership membership = membershipRepository
                .findAndLockByUserId(userId, MembershipStatus.ACTIVE)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        membership.acceptWork(accepting);
        membershipRepository.flush();
    }

    @Transactional
    public UUID addMember(UUID userId, UUID roleId, Optional<UUID> teamId, MembershipStatus status) {
        return membershipRepository
                .save(new TenantMembership(userId, roleId, teamId.orElse(null), status))
                .getId();
    }

    /** The active membership of the user, locked for share (docs/architecture.md, "Records of one customer"). */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<TenantMembership> lockActiveMembership(UUID userId) {
        return membershipRepository.findAndLockSharedByUserId(userId, MembershipStatus.ACTIVE);
    }

    /** Remembers when the user last entered the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTenantEntered(UUID userId, UUID tenantId) {
        membershipRepository.recordTenantEntered(userId, tenantId, clock.instant());
    }
}
