package nz.co.fernwork.crm.tenancy.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.role.RoleService.RoleFacts;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class RoleChangeRuleTests {

    private static final UUID ME = UUID.randomUUID();
    private static final UUID COLLEAGUE = UUID.randomUUID();

    private static final Set<Permission> MANAGER_PERMISSIONS =
            Set.of(Permission.MANAGE_MEMBERS, Permission.USE_POOL, Permission.DELETE_RECORDS);

    private static RoleFacts role(
            AccessScope scope, AccessScope createScope, HandOverScope handOverScope, Set<Permission> permissions) {
        return new RoleFacts(UUID.randomUUID(), false, scope, createScope, handOverScope, permissions);
    }

    private static final RoleFacts ADMIN_ROLE =
            new RoleFacts(UUID.randomUUID(), true, AccessScope.ALL, AccessScope.ALL, HandOverScope.ALL, Set.of());
    private static final RoleFacts SALES_REP =
            role(AccessScope.OWN, AccessScope.OWN, HandOverScope.NONE, Set.of(Permission.USE_POOL));
    private static final RoleFacts MANAGER_ROLE =
            role(AccessScope.TEAM, AccessScope.TEAM, HandOverScope.TEAM, MANAGER_PERMISSIONS);
    /** Sees everything and changes settings: more than a manager. */
    private static final RoleFacts OFFICE_MANAGER = role(
            AccessScope.ALL,
            AccessScope.TEAM,
            HandOverScope.ALL,
            Set.of(Permission.USE_POOL, Permission.MANAGE_SETTINGS));

    private static CurrentMember actor(boolean admin, Set<Permission> permissions) {
        return new CurrentMember(
                ME,
                UUID.randomUUID(),
                UUID.randomUUID(),
                admin,
                AccessScope.TEAM,
                AccessScope.TEAM,
                HandOverScope.TEAM,
                permissions,
                Optional.empty());
    }

    private static final CurrentMember ADMIN = actor(true, Set.of());
    private static final CurrentMember MANAGER = actor(false, MANAGER_PERMISSIONS);

    private static void fails(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(code));
    }

    @Test
    void changingRolesNeedsManageMembers() {
        CurrentMember withoutIt = actor(false, Set.of(Permission.USE_POOL));
        fails(() -> RoleChangeRule.check(withoutIt, COLLEAGUE, SALES_REP, SALES_REP, 1), ErrorCode.FORBIDDEN);
        assertThatCode(() -> RoleChangeRule.check(MANAGER, COLLEAGUE, SALES_REP, MANAGER_ROLE, 1))
                .doesNotThrowAnyException();
    }

    @Test
    void onlyAnAdminGivesOrTakesAwayTheAdminRole() {
        fails(() -> RoleChangeRule.check(MANAGER, COLLEAGUE, SALES_REP, ADMIN_ROLE, 1), ErrorCode.FORBIDDEN);
        fails(() -> RoleChangeRule.check(MANAGER, COLLEAGUE, ADMIN_ROLE, SALES_REP, 1), ErrorCode.FORBIDDEN);
        assertThatCode(() -> RoleChangeRule.check(ADMIN, COLLEAGUE, SALES_REP, ADMIN_ROLE, 1))
                .doesNotThrowAnyException();
        assertThatCode(() -> RoleChangeRule.check(ADMIN, COLLEAGUE, ADMIN_ROLE, SALES_REP, 1))
                .doesNotThrowAnyException();
    }

    @Test
    void somebodyWhoIsNotAnAdminGivesNoRoleAboveTheirOwn() {
        fails(() -> RoleChangeRule.check(MANAGER, COLLEAGUE, SALES_REP, OFFICE_MANAGER, 1), ErrorCode.FORBIDDEN);
        assertThatCode(() -> RoleChangeRule.check(ADMIN, COLLEAGUE, SALES_REP, OFFICE_MANAGER, 1))
                .doesNotThrowAnyException();
    }

    @Test
    void somebodyWhoIsNotAnAdminLeavesMembersAboveThemAlone() {
        fails(() -> RoleChangeRule.check(MANAGER, COLLEAGUE, OFFICE_MANAGER, SALES_REP, 1), ErrorCode.FORBIDDEN);
    }

    @Test
    void aRoleIsWithinTheActorsOnlyWhenNoPermissionOrScopeIsWider() {
        assertThat(RoleChangeRule.within(MANAGER, MANAGER_ROLE)).isTrue();
        assertThat(RoleChangeRule.within(MANAGER, SALES_REP)).isTrue();
        assertThat(RoleChangeRule.within(
                        MANAGER,
                        role(AccessScope.TEAM, AccessScope.TEAM, HandOverScope.TEAM, Set.of(Permission.USE_INBOX))))
                .isFalse();
        assertThat(RoleChangeRule.within(MANAGER, role(AccessScope.ALL, AccessScope.OWN, HandOverScope.NONE, Set.of())))
                .isFalse();
        assertThat(RoleChangeRule.within(MANAGER, role(AccessScope.OWN, AccessScope.OWN, HandOverScope.ALL, Set.of())))
                .isFalse();
    }

    @Test
    void somebodyWhoIsNotAnAdminCannotChangeTheirOwnRole() {
        fails(() -> RoleChangeRule.check(MANAGER, ME, SALES_REP, SALES_REP, 1), ErrorCode.FORBIDDEN);
    }

    @Test
    void invitingNeedsManageMembersAndARoleWithinTheActorsOwn() {
        assertThatCode(() -> RoleChangeRule.checkInvitation(MANAGER, SALES_REP)).doesNotThrowAnyException();
        assertThatCode(() -> RoleChangeRule.checkInvitation(ADMIN, ADMIN_ROLE)).doesNotThrowAnyException();
        fails(() -> RoleChangeRule.checkInvitation(MANAGER, ADMIN_ROLE), ErrorCode.FORBIDDEN);
        fails(() -> RoleChangeRule.checkInvitation(MANAGER, OFFICE_MANAGER), ErrorCode.FORBIDDEN);
        fails(
                () -> RoleChangeRule.checkInvitation(actor(false, Set.of(Permission.USE_POOL)), SALES_REP),
                ErrorCode.FORBIDDEN);
    }

    @Test
    void nobodyDeactivatesThemselvesNotEvenAnAdmin() {
        fails(() -> RoleChangeRule.checkDeactivation(ADMIN, ME, ADMIN_ROLE), ErrorCode.CANNOT_DEACTIVATE_SELF);
        fails(() -> RoleChangeRule.checkDeactivation(MANAGER, ME, MANAGER_ROLE), ErrorCode.CANNOT_DEACTIVATE_SELF);
    }

    @Test
    void aManagerDeactivatesOnlyMembersWithinTheirRole() {
        assertThatCode(() -> RoleChangeRule.checkDeactivation(MANAGER, COLLEAGUE, SALES_REP))
                .doesNotThrowAnyException();
        fails(() -> RoleChangeRule.checkDeactivation(MANAGER, COLLEAGUE, ADMIN_ROLE), ErrorCode.FORBIDDEN);
        fails(() -> RoleChangeRule.checkDeactivation(MANAGER, COLLEAGUE, OFFICE_MANAGER), ErrorCode.FORBIDDEN);
        assertThatCode(() -> RoleChangeRule.checkDeactivation(ADMIN, COLLEAGUE, ADMIN_ROLE))
                .doesNotThrowAnyException();
        fails(
                () -> RoleChangeRule.checkDeactivation(actor(false, Set.of(Permission.USE_POOL)), COLLEAGUE, SALES_REP),
                ErrorCode.FORBIDDEN);
    }

    @Test
    void aManagerChangesTheTeamOfOthersWithinTheirRoleButNotTheirOwn() {
        assertThatCode(() -> RoleChangeRule.checkMemberChange(MANAGER, COLLEAGUE, SALES_REP))
                .doesNotThrowAnyException();
        fails(() -> RoleChangeRule.checkMemberChange(MANAGER, ME, MANAGER_ROLE), ErrorCode.FORBIDDEN);
        fails(() -> RoleChangeRule.checkMemberChange(MANAGER, COLLEAGUE, OFFICE_MANAGER), ErrorCode.FORBIDDEN);
        assertThatCode(() -> RoleChangeRule.checkMemberChange(ADMIN, ME, ADMIN_ROLE))
                .doesNotThrowAnyException();
    }

    @Test
    void theLastAdminKeepsTheRole() {
        fails(() -> RoleChangeRule.check(ADMIN, ME, ADMIN_ROLE, SALES_REP, 0), ErrorCode.ONLY_ADMIN);
        assertThatCode(() -> RoleChangeRule.check(ADMIN, ME, ADMIN_ROLE, SALES_REP, 1))
                .doesNotThrowAnyException();
    }
}
