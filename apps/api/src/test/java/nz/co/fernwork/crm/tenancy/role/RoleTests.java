package nz.co.fernwork.crm.tenancy.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.EnumSet;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class RoleTests {

    @Test
    void aCopyKeepsTheReachesAndPermissionsUnderTheNewName() {
        Role copy = Role.manager().copyAs("Estimator");

        assertThat(copy.getName()).isEqualTo("Estimator");
        assertThat(copy.isAdmin()).isFalse();
        assertThat(copy.getScope()).isEqualTo(AccessScope.TEAM);
        assertThat(copy.getHandOverScope()).isEqualTo(HandOverScope.TEAM);
        assertThat(copy.getPermissions()).isEqualTo(Role.manager().getPermissions());
    }

    @Test
    void aCopyOfAdminIsAnOrdinaryRoleWithEveryPermission() {
        Role copy = Role.administrator().copyAs("Office manager");

        assertThat(copy.isAdmin()).isFalse();
        assertThat(copy.getScope()).isEqualTo(AccessScope.ALL);
        assertThat(copy.getPermissions()).containsExactlyInAnyOrder(Permission.values());
    }

    @Test
    void aChangeReportsOnlyTheFieldsThatChanged() {
        Role role = Role.salesRep();
        EnumSet<Permission> fewer = EnumSet.copyOf(role.getPermissions());
        fewer.remove(Permission.USE_POOL);

        var changed = role.change("Sales rep", AccessScope.TEAM, AccessScope.OWN, HandOverScope.TEAM, fewer);

        assertThat(changed).containsExactly("scope", "permissions");
        assertThat(role.getScope()).isEqualTo(AccessScope.TEAM);
        assertThat(role.getPermissions()).doesNotContain(Permission.USE_POOL);
    }

    @Test
    void theAdminRoleCannotBeChangedOrDeleted() {
        Role admin = Role.administrator();

        assertThatThrownBy(() -> admin.change(
                        "Boss", AccessScope.OWN, AccessScope.OWN, HandOverScope.NONE, EnumSet.noneOf(Permission.class)))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThatThrownBy(() -> admin.delete(Instant.now()))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.FORBIDDEN));
        assertThat(admin.getName()).isEqualTo("Admin");
    }
}
