package nz.co.fernwork.crm.tenancy.member;

import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.role.RoleService.RoleFacts;

/** Who may give a member another role (docs/domain-model.md, "Members, teams and roles"). */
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
