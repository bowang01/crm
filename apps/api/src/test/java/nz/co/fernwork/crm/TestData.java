package nz.co.fernwork.crm;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.tenancy.member.MembershipService;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import nz.co.fernwork.crm.tenancy.role.RoleService;
import nz.co.fernwork.crm.tenancy.team.TeamService;
import nz.co.fernwork.crm.tenancy.tenant.TenantProvisioningService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.springframework.boot.test.context.TestComponent;

/** Creates tenants, users and memberships for tests. Emails are unique, because tests share the database. */
@TestComponent
public class TestData {

    public static final String PASSWORD = "Test-password-1";

    private final TenantProvisioningService tenantProvisioningService;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final UserAccountService userAccountService;
    private final RoleService roleService;
    private final MembershipService membershipService;
    private final TeamService teamService;

    TestData(
            TenantProvisioningService tenantProvisioningService,
            TenantTransactionRunner tenantTransactionRunner,
            UserAccountService userAccountService,
            RoleService roleService,
            MembershipService membershipService,
            TeamService teamService) {
        this.tenantProvisioningService = tenantProvisioningService;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.userAccountService = userAccountService;
        this.roleService = roleService;
        this.membershipService = membershipService;
        this.teamService = teamService;
    }

    public UUID createTenant(String name) {
        return tenantProvisioningService.createTenant(name);
    }

    public String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    public UUID createUser(String email) {
        return userAccountService.create(email, "Test User", PASSWORD);
    }

    public UUID addMember(UUID tenantId, UUID userId, String roleName) {
        return addMember(tenantId, userId, roleName, MembershipStatus.ACTIVE);
    }

    /** A member of a new team with the given name. */
    public UUID memberInTeam(UUID tenantId, UUID userId, String roleName, String teamName) {
        return tenantTransactionRunner.inTenant(tenantId, () -> {
            UUID team = teamService.create(teamName);
            return membershipService.addMember(
                    userId, roleService.findRoleIdsByName().get(roleName), Optional.of(team), MembershipStatus.ACTIVE);
        });
    }

    public UUID createTeam(UUID tenantId, String teamName) {
        return tenantTransactionRunner.inTenant(tenantId, () -> teamService.create(teamName));
    }

    /** An active member of an existing team. */
    public UUID addMemberToTeam(UUID tenantId, UUID userId, String roleName, UUID teamId) {
        return tenantTransactionRunner.inTenant(
                tenantId,
                () -> membershipService.addMember(
                        userId,
                        roleService.findRoleIdsByName().get(roleName),
                        Optional.of(teamId),
                        MembershipStatus.ACTIVE));
    }

    public UUID addMember(UUID tenantId, UUID userId, String roleName, MembershipStatus status) {
        return tenantTransactionRunner.inTenant(tenantId, () -> {
            Map<String, UUID> roleIds = roleService.findRoleIdsByName();
            return membershipService.addMember(userId, roleIds.get(roleName), Optional.empty(), status);
        });
    }
}
