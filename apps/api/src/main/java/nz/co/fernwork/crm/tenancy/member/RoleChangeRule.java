package nz.co.fernwork.crm.tenancy.member;

import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.role.RoleService.RoleFacts;

/** Who may give a member another role, change their team or deactivate them (docs/domain-model.md, "Members, teams and roles"). */
final class RoleChangeRule {

    private RoleChangeRule() {}

    /**
     * FORBIDDEN unless the actor manages members. Somebody who is not an admin cannot change their own role, and
     * both the member's role now and the new role must be within their own: no Admin, no permission they lack and no
     * wider scope. ONLY_ADMIN when the last active admin would lose the role.
     *
     * @param otherActiveAdmins active members with the Admin role besides the target
     */
    static void check(
            CurrentMember actor, UUID targetUserId, RoleFacts currentRole, RoleFacts newRole, long otherActiveAdmins) {
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        if (!actor.admin()
                && (targetUserId.equals(actor.userId()) || !within(actor, currentRole) || !within(actor, newRole))) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        if (currentRole.admin() && !newRole.admin() && otherActiveAdmins == 0) {
            throw new CrmException(ErrorCode.ONLY_ADMIN);
        }
    }

    /**
     * Who may invite with a role, resend an invitation or cancel one (docs/adr/0022-member-invitations.md): FORBIDDEN
     * unless the actor manages members and the role is within their own, as when changing a member's role.
     */
    static void checkInvitation(CurrentMember actor, RoleFacts role) {
        if (!actor.may(Permission.MANAGE_MEMBERS) || !within(actor, role)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * Who may change a member's team or bring a deactivated member back (docs/adr/0023): FORBIDDEN unless the actor
     * manages members; somebody who is not an admin cannot do it for themselves, nor for a member whose role is not
     * within their own.
     */
    static void checkMemberChange(CurrentMember actor, UUID targetUserId, RoleFacts targetRole) {
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        if (!actor.admin() && (targetUserId.equals(actor.userId()) || !within(actor, targetRole))) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
    }

    /**
     * Who may deactivate a member (docs/adr/0023): as for changing a member, and nobody deactivates themselves
     * (CANNOT_DEACTIVATE_SELF, admins too). The successor must be another active member, checked by the caller.
     */
    static void checkDeactivation(CurrentMember actor, UUID targetUserId, RoleFacts targetRole) {
        if (!actor.may(Permission.MANAGE_MEMBERS)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        if (targetUserId.equals(actor.userId())) {
            throw new CrmException(ErrorCode.CANNOT_DEACTIVATE_SELF);
        }
        checkMemberChange(actor, targetUserId, targetRole);
    }

    /**
     * Whether the role gives nothing the actor lacks: not Admin, every permission the actor's own, and each scope no
     * wider than the actor's. The scope enums are declared from narrow to wide (OWN, TEAM, ALL; NONE, TEAM, ALL).
     */
    static boolean within(CurrentMember actor, RoleFacts role) {
        if (actor.admin()) {
            return true;
        }
        return !role.admin()
                && actor.permissions().containsAll(role.permissions())
                && role.scope().compareTo(actor.scope()) <= 0
                && role.createScope().compareTo(actor.createScope()) <= 0
                && role.handOverScope().compareTo(actor.handOverScope()) <= 0;
    }
}
