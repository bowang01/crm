package nz.co.fernwork.crm.tenancy.member;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.role.RoleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the memberships of the current tenant. Sprint 1 adds inviting, changing the team and deactivating. */
@Service
public class MembershipService {

    private final MembershipRepository membershipRepository;
    private final RoleService roleService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    MembershipService(
            MembershipRepository membershipRepository,
            RoleService roleService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.membershipRepository = membershipRepository;
        this.roleService = roleService;
        this.auditLogService = auditLogService;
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
        if (!userId.equals(member.userId()) && !member.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        TenantMembership membership = membershipRepository
                .findAndLockByUserId(userId, MembershipStatus.ACTIVE)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        membership.acceptWork(accepting);
        membershipRepository.flush();
    }

    /**
     * Gives an active member another role (RoleChangeRule says who may). Locks the membership, then the new role for
     * share so it is not deleted meanwhile; taking the Admin role away also locks that role, so the last admin always
     * stays. Goes to the audit log.
     */
    @Transactional
    public void changeRole(UUID userId, UUID roleId, int version) {
        CurrentMember actor = currentUser.requireMember();
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        TenantMembership membership = membershipRepository
                .findAndLockByUserId(userId, MembershipStatus.ACTIVE)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        membership.checkVersion(version);
        if (membership.getRoleId().equals(roleId)) {
            return;
        }
        // A membership's role is never deleted while it is in use (RoleService.delete), so it is there
        RoleService.RoleFacts currentRole = roleService
                .find(membership.getRoleId())
                .orElseThrow(() -> new IllegalStateException("Membership without its role"));
        RoleService.RoleFacts newRole =
                roleService.lockForMember(roleId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (currentRole.admin() && !newRole.admin()) {
            roleService.lockAdministrator();
        }
        long otherAdmins = membershipRepository.countAdminsOtherThan(userId, MembershipStatus.ACTIVE);
        RoleChangeRule.check(actor, userId, currentRole, newRole, otherAdmins);
        membership.changeRole(newRole.id());
        membershipRepository.flush();
        auditLogService.recordPermissionChange(
                actor.userId(), "tenant_memberships", membership.getId(), List.of("role"));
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

    /**
     * Entering the tenant accepts the user's invitation (docs/adr/0022-member-invitations.md): an INVITED membership
     * becomes ACTIVE, locked for the change. Any other membership stays as it is.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void acceptInvitation(UUID userId) {
        membershipRepository
                .findAndLockByUserId(userId, MembershipStatus.INVITED)
                .ifPresent(TenantMembership::acceptInvitation);
        membershipRepository.flush();
    }

    /** Remembers when the user last entered the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordTenantEntered(UUID userId, UUID tenantId) {
        membershipRepository.recordTenantEntered(userId, tenantId, clock.instant());
    }
}
