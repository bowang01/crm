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
import nz.co.fernwork.crm.tenancy.role.RoleService.RoleFacts;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import nz.co.fernwork.crm.tenancy.team.TeamService;
import nz.co.fernwork.crm.tenancy.user.AccountSetupService;
import nz.co.fernwork.crm.tenancy.user.DemoAccounts;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService.UserSummary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Invites people to the current business, resends and cancels invitations (docs/adr/0022-member-invitations.md). An
 * invitation is a membership with status INVITED; a person without a password also gets a set-up link. The email is
 * sent by the caller after the commit (InvitationMailer).
 */
@Service
public class MemberInvitationService {

    private static final String MEMBERSHIPS_TABLE = "tenant_memberships";

    private final MembershipRepository membershipRepository;
    private final RoleService roleService;
    private final TeamService teamService;
    private final UserAccountService userAccountService;
    private final AccountSetupService accountSetupService;
    private final TenantProfileService tenantProfileService;
    private final AuditLogService auditLogService;
    private final CurrentUser currentUser;
    private final Clock clock;

    MemberInvitationService(
            MembershipRepository membershipRepository,
            RoleService roleService,
            TeamService teamService,
            UserAccountService userAccountService,
            AccountSetupService accountSetupService,
            TenantProfileService tenantProfileService,
            AuditLogService auditLogService,
            CurrentUser currentUser,
            Clock clock) {
        this.membershipRepository = membershipRepository;
        this.roleService = roleService;
        this.teamService = teamService;
        this.userAccountService = userAccountService;
        this.accountSetupService = accountSetupService;
        this.tenantProfileService = tenantProfileService;
        this.auditLogService = auditLogService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * What the invitation email needs. setupToken is the new set-up link's token, shown once; empty for somebody who
     * already has a password.
     */
    public record Invitation(
            UUID userId,
            String email,
            String personName,
            String businessName,
            String inviterName,
            Optional<String> setupToken) {}

    /**
     * Invites the person with this email (case ignored) with a role; a new user is made without a password. The role
     * is locked for share, so it is not deleted meanwhile. FORBIDDEN unless the actor may give the role; NOT_FOUND
     * for an unknown role; CONFLICT for a deactivated account or the email of a deleted one; ALREADY_MEMBER for
     * somebody who already is a member, invited or deactivated included. Goes to the audit log.
     */
    @Transactional
    public Invitation invite(String name, String email, UUID roleId, Optional<UUID> teamId) {
        CurrentMember actor = requireManager();
        RoleFacts role = roleService.lockForMember(roleId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        RoleChangeRule.checkInvitation(actor, role);
        String address = email.strip();
        if (DemoAccounts.isDemoEmail(address)) {
            throw new CrmException(ErrorCode.CONFLICT, "This email belongs to the demo business");
        }
        Optional<UUID> existing = userAccountService.findIdByEmail(address);
        if (existing.isPresent() && !userAccountService.isActive(existing.get())) {
            throw new CrmException(ErrorCode.CONFLICT, "The account with this email is deactivated");
        }
        if (existing.isEmpty() && userAccountService.emailTaken(address)) {
            throw new CrmException(ErrorCode.CONFLICT, "This email belonged to a deleted account; use another one");
        }
        UUID userId = existing.orElseGet(() -> userAccountService.createWithoutPassword(address, name.strip()));
        if (membershipRepository.findAndLockAnyByUserId(userId).isPresent()) {
            throw new CrmException(ErrorCode.ALREADY_MEMBER);
        }
        // The team is locked for share after the role, so it is not deleted meanwhile (docs/adr/0023)
        if (teamId.isPresent() && teamService.lockForMember(teamId.get()).isEmpty()) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        UUID team = teamId.orElse(null);
        if (membershipRepository.restoreAsInvited(actor.tenantId(), userId, role.id(), team, clock.instant()) == 0) {
            membershipRepository.save(new TenantMembership(userId, role.id(), team, MembershipStatus.INVITED));
            membershipRepository.flush();
        }
        TenantMembership membership = membershipRepository
                .findAndLockByUserId(userId, MembershipStatus.INVITED)
                .orElseThrow(() -> new IllegalStateException("The invitation was not written"));
        auditLogService.recordPermissionChange(
                actor.userId(), MEMBERSHIPS_TABLE, membership.getId(), List.of("invitation"));
        return invitation(actor, userId);
    }

    /**
     * Sends an invitation not accepted yet again; a person without a password gets a new set-up link, which ends the
     * older one. NOT_FOUND for somebody who is no member; CONFLICT once the invitation was accepted.
     */
    @Transactional
    public Invitation resend(UUID userId) {
        CurrentMember actor = requireManager();
        TenantMembership membership = lockInvitation(actor, userId);
        auditLogService.recordPermissionChange(
                actor.userId(), MEMBERSHIPS_TABLE, membership.getId(), List.of("invitation_resent"));
        return invitation(actor, userId);
    }

    /**
     * Takes back an invitation not accepted yet: the membership is soft-deleted and the open set-up links of a person
     * without a password end. NOT_FOUND for somebody who is no member; CONFLICT once the invitation was accepted.
     */
    @Transactional
    public void cancel(UUID userId) {
        CurrentMember actor = requireManager();
        TenantMembership membership = lockInvitation(actor, userId);
        membership.cancelInvitation(clock.instant());
        membershipRepository.flush();
        if (!userAccountService.hasPassword(userId)) {
            accountSetupService.endSetupLinks(userId);
        }
        auditLogService.recordPermissionChange(
                actor.userId(), MEMBERSHIPS_TABLE, membership.getId(), List.of("invitation_cancelled"));
    }

    private CurrentMember requireManager() {
        CurrentMember actor = currentUser.requireMember();
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return actor;
    }

    /** The invitation, locked; the actor must be allowed to give its role. */
    private TenantMembership lockInvitation(CurrentMember actor, UUID userId) {
        TenantMembership membership = membershipRepository
                .findAndLockAnyByUserId(userId)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        membership.requireInvited();
        // A membership's role is never deleted while it is in use (RoleService.delete), so it is there
        RoleFacts role = roleService
                .find(membership.getRoleId())
                .orElseThrow(() -> new IllegalStateException("Membership without its role"));
        RoleChangeRule.checkInvitation(actor, role);
        return membership;
    }

    private Invitation invitation(CurrentMember actor, UUID userId) {
        UserSummary person =
                userAccountService.findSummary(userId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Optional<String> token = userAccountService.hasPassword(userId)
                ? Optional.empty()
                : Optional.of(accountSetupService.newSetupLink(userId));
        String inviter = userAccountService
                .findSummary(actor.userId())
                .map(UserSummary::displayName)
                .orElse("");
        return new Invitation(
                userId,
                person.email(),
                person.displayName(),
                tenantProfileService.current().name(),
                inviter,
                token);
    }
}
