package nz.co.fernwork.crm.tenancy.member;

import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.role.RoleService;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.MemberWorkListener;
import nz.co.fernwork.crm.tenancy.team.TeamService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages the memberships of the current tenant: roles, teams, pausing pool assignments, deactivating and bringing
 * back (docs/adr/0023). Inviting is MemberInvitationService.
 */
@Service
public class MembershipService {

    private static final String MEMBERSHIPS_TABLE = "tenant_memberships";

    private final MembershipRepository membershipRepository;
    private final RoleService roleService;
    private final TeamService teamService;
    private final MemberQueries memberQueries;
    private final ObjectProvider<MemberWorkListener> workListeners;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    MembershipService(
            MembershipRepository membershipRepository,
            RoleService roleService,
            TeamService teamService,
            MemberQueries memberQueries,
            ObjectProvider<MemberWorkListener> workListeners,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.membershipRepository = membershipRepository;
        this.roleService = roleService;
        this.teamService = teamService;
        this.memberQueries = memberQueries;
        this.workListeners = workListeners;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Every listener in its @Order: sales first, so rows that follow a record see where it went. */
    private void eachListener(Consumer<MemberWorkListener> call) {
        workListeners.orderedStream().forEach(call);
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

    /**
     * Moves a member to another team, or to none (docs/adr/0023). Locks the membership, then the new team for share;
     * every record they own moves along (MemberWorkListener). Any status but a cancelled invitation. Goes to the
     * audit log.
     */
    @Transactional
    public void changeTeam(UUID userId, Optional<UUID> teamId, int version) {
        CurrentMember actor = currentUser.requireMember();
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        TenantMembership membership = membershipRepository
                .findAndLockAnyByUserId(userId)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        membership.checkVersion(version);
        RoleChangeRule.checkMemberChange(actor, userId, roleOf(membership));
        if (teamId.isPresent() && teamService.lockForMember(teamId.get()).isEmpty()) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        if (!membership.changeTeam(teamId)) {
            return;
        }
        membershipRepository.flush();
        eachListener(listener -> listener.teamChanged(actor.tenantId(), userId, teamId));
        auditLogService.recordPermissionChange(actor.userId(), MEMBERSHIPS_TABLE, membership.getId(), List.of("team"));
    }

    /**
     * The open work of a member that would move when they are deactivated, per kind; for those who may deactivate
     * them.
     */
    @Transactional(readOnly = true)
    public Map<MemberWorkListener.OpenWork, Long> openWork(UUID userId) {
        CurrentMember actor = currentUser.requireMember();
        TenantMembership membership =
                membershipRepository.findAnyByUserId(userId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        RoleChangeRule.checkMemberChange(actor, userId, roleOf(membership));
        Map<MemberWorkListener.OpenWork, Long> work = new EnumMap<>(MemberWorkListener.OpenWork.class);
        for (MemberWorkListener.OpenWork kind : MemberWorkListener.OpenWork.values()) {
            work.put(kind, 0L);
        }
        eachListener(listener -> work.putAll(listener.openWork(actor.tenantId(), userId)));
        return work;
    }

    /**
     * Deactivates an active member (docs/adr/0023): their open work moves to the successor, an active colleague, with
     * the successor's team. Locks both memberships for update in the order of their user ids, so two deactivations
     * that give work to each other cannot deadlock, and no record is given to either meanwhile. Nobody deactivates
     * themselves (CANNOT_DEACTIVATE_SELF); CONFLICT unless the member is active; the last active admin cannot be
     * deactivated (ONLY_ADMIN). Goes to the audit log.
     */
    @Transactional
    public void deactivate(UUID userId, UUID successorId, int version) {
        CurrentMember actor = currentUser.requireMember();
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        if (userId.equals(actor.userId())) {
            throw new CrmException(ErrorCode.CANNOT_DEACTIVATE_SELF);
        }
        if (successorId.equals(userId)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The work must go to somebody else");
        }
        Optional<TenantMembership> successorMembership = Optional.empty();
        if (successorId.compareTo(userId) < 0) {
            successorMembership = membershipRepository.findAndLockAnyByUserId(successorId);
        }
        TenantMembership membership = membershipRepository
                .findAndLockAnyByUserId(userId)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (successorId.compareTo(userId) > 0) {
            successorMembership = membershipRepository.findAndLockAnyByUserId(successorId);
        }
        membership.checkVersion(version);
        RoleService.RoleFacts role = roleOf(membership);
        RoleChangeRule.checkDeactivation(actor, userId, role);
        Optional<UUID> successorTeam = successorMembership
                .filter(successor -> successor.getStatus() == MembershipStatus.ACTIVE)
                .flatMap(successor -> memberQueries.findActive(successorId))
                .map(MemberLookupService.ActiveMember::teamId)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND, "The successor is not an active member"));
        if (role.admin()) {
            roleService.lockAdministrator();
            if (membershipRepository.countAdminsOtherThan(userId, MembershipStatus.ACTIVE) == 0) {
                throw new CrmException(ErrorCode.ONLY_ADMIN);
            }
        }
        membership.deactivate();
        membershipRepository.flush();
        eachListener(listener -> listener.deactivated(actor.tenantId(), userId, successorId, successorTeam));
        auditLogService.recordPermissionChange(
                actor.userId(), MEMBERSHIPS_TABLE, membership.getId(), List.of("status"));
    }

    /**
     * Brings a deactivated member back with their role and team (docs/adr/0023); the work that moved away stays where
     * it went. CONFLICT unless the member is deactivated. Goes to the audit log.
     */
    @Transactional
    public void reactivate(UUID userId, int version) {
        CurrentMember actor = currentUser.requireMember();
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        TenantMembership membership = membershipRepository
                .findAndLockAnyByUserId(userId)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        membership.checkVersion(version);
        RoleChangeRule.checkMemberChange(actor, userId, roleOf(membership));
        membership.reactivate();
        membershipRepository.flush();
        auditLogService.recordPermissionChange(
                actor.userId(), MEMBERSHIPS_TABLE, membership.getId(), List.of("status"));
    }

    // A membership's role is never deleted while it is in use (RoleService.delete), so it is there
    private RoleService.RoleFacts roleOf(TenantMembership membership) {
        return roleService
                .find(membership.getRoleId())
                .orElseThrow(() -> new IllegalStateException("Membership without its role"));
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
