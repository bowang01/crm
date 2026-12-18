package nz.co.fernwork.crm.tenancy.devdata;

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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Local development only: creates the invented businesses ABC Builders and XYZ Plumbing with their
 * members, once. The password comes from CRM_DEV_SEED_PASSWORD and is never committed; without it
 * nothing is created.
 */
@Component
@Profile("dev")
class DevDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataSeeder.class);

    private static final String SALES_REP = "Sales rep";
    private static final String MANAGER = "Manager";
    private static final String ADMIN = "Admin";

    private final TenantProvisioningService tenantProvisioningService;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final UserAccountService userAccountService;
    private final RoleService roleService;
    private final TeamService teamService;
    private final MembershipService membershipService;
    private final String password;

    DevDataSeeder(
            TenantProvisioningService tenantProvisioningService,
            TenantTransactionRunner tenantTransactionRunner,
            UserAccountService userAccountService,
            RoleService roleService,
            TeamService teamService,
            MembershipService membershipService,
            @Value("${crm.dev-seed.password:}") String password) {
        this.tenantProvisioningService = tenantProvisioningService;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.userAccountService = userAccountService;
        this.roleService = roleService;
        this.teamService = teamService;
        this.membershipService = membershipService;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (password.isBlank()) {
            log.info("Development data skipped: CRM_DEV_SEED_PASSWORD is not set");
            return;
        }
        if (userAccountService.existsByEmail("olivia@abc.example.com")) {
            return;
        }

        UUID olivia = userAccountService.create("olivia@abc.example.com", "Olivia Reid", password);
        UUID mark = userAccountService.create("mark@abc.example.com", "Mark Turner", password);
        UUID wendy = userAccountService.create("wendy@abc.example.com", "Wendy Cole", password);
        UUID tom = userAccountService.create("tom@example.com", "Tom Baker", password);
        UUID lucy = userAccountService.create("lucy@abc.example.com", "Lucy Chen", password);
        UUID rawiri = userAccountService.create("rawiri@abc.example.com", "Rawiri Parata", password);
        UUID gary = userAccountService.create("gary@abc.example.com", "Gary Holt", password);
        UUID xavier = userAccountService.create("xavier@xyz.example.com", "Xavier Young", password);
        UUID zoe = userAccountService.create("zoe@xyz.example.com", "Zoe Marsh", password);

        UUID abc = tenantProvisioningService.createTenant("ABC Builders");
        tenantTransactionRunner.inTenant(abc, () -> {
            Map<String, UUID> roleIds = roleService.findRoleIdsByName();
            UUID auckland = teamService.create("Auckland");
            UUID wellington = teamService.create("Wellington");
            addMember(olivia, roleIds.get(ADMIN), null, MembershipStatus.ACTIVE);
            addMember(mark, roleIds.get(MANAGER), auckland, MembershipStatus.ACTIVE);
            addMember(wendy, roleIds.get(MANAGER), wellington, MembershipStatus.ACTIVE);
            addMember(tom, roleIds.get(SALES_REP), auckland, MembershipStatus.ACTIVE);
            addMember(lucy, roleIds.get(SALES_REP), auckland, MembershipStatus.ACTIVE);
            addMember(rawiri, roleIds.get(SALES_REP), wellington, MembershipStatus.ACTIVE);
            addMember(gary, roleIds.get(SALES_REP), wellington, MembershipStatus.INACTIVE);
            return abc;
        });

        UUID xyz = tenantProvisioningService.createTenant("XYZ Plumbing");
        tenantTransactionRunner.inTenant(xyz, () -> {
            Map<String, UUID> roleIds = roleService.findRoleIdsByName();
            UUID sales = teamService.create("Sales");
            addMember(xavier, roleIds.get(ADMIN), null, MembershipStatus.ACTIVE);
            addMember(zoe, roleIds.get(MANAGER), sales, MembershipStatus.ACTIVE);
            addMember(tom, roleIds.get(SALES_REP), sales, MembershipStatus.ACTIVE);
            return xyz;
        });
        log.info("Development data created: ABC Builders and XYZ Plumbing");
    }

    private void addMember(UUID userId, UUID roleId, UUID teamId, MembershipStatus status) {
        membershipService.addMember(userId, roleId, Optional.ofNullable(teamId), status);
    }
}
