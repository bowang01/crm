package nz.co.fernwork.crm.tenancy.demo;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.tenancy.auth.SessionService;
import nz.co.fernwork.crm.tenancy.member.MembershipService;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import nz.co.fernwork.crm.tenancy.role.RoleService;
import nz.co.fernwork.crm.tenancy.spi.DemoData;
import nz.co.fernwork.crm.tenancy.spi.DemoDataListener;
import nz.co.fernwork.crm.tenancy.team.TeamService;
import nz.co.fernwork.crm.tenancy.tenant.TenantProvisioningService;
import nz.co.fernwork.crm.tenancy.user.UserAccountService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The public demo business (docs/adr/0024): visitors of the landing page enter it as one of three invented members,
 * without a password, and it is made again every night or when its Admin asks. Only while crm.demo.enabled is true;
 * otherwise there is no way in, and nothing is made.
 */
@Service
public class DemoBusinessService {

    private static final Logger log = LoggerFactory.getLogger(DemoBusinessService.class);

    static final String BUSINESS_NAME = "Fernwork Demo Builders";
    static final ZoneId ZONE = ZoneId.of("Pacific/Auckland");
    static final String HAMILTON = "Hamilton";
    static final String AUCKLAND = "Auckland";

    /** One invented member: the role by its default name, the team and what they do in the demo data. */
    private record Member(String email, String displayName, String roleName, Optional<String> team, String kind) {}

    private static final List<Member> MEMBERS = List.of(
            member(DemoRole.ADMIN, Optional.empty(), DemoData.ADMIN),
            member(DemoRole.MANAGER, Optional.of(HAMILTON), DemoData.MANAGER),
            member(DemoRole.SALES_REP, Optional.of(HAMILTON), DemoData.SALES_REP),
            new Member(
                    "ben.carter@demo.example.com",
                    "Ben Carter",
                    "Sales rep",
                    Optional.of(HAMILTON),
                    DemoData.SALES_REP),
            new Member(
                    "mere.tautahi@demo.example.com",
                    "Mere Tautahi",
                    "Manager",
                    Optional.of(AUCKLAND),
                    DemoData.MANAGER),
            new Member(
                    "liam.oconnor@demo.example.com",
                    "Liam O'Connor",
                    "Sales rep",
                    Optional.of(AUCKLAND),
                    DemoData.SALES_REP));

    private final boolean enabled;
    private final JdbcClient jdbcClient;
    private final TenantProvisioningService tenantProvisioningService;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final DemoTenantPurge demoTenantPurge;
    private final UserAccountService userAccountService;
    private final RoleService roleService;
    private final TeamService teamService;
    private final MembershipService membershipService;
    private final SessionService sessionService;
    private final CurrentUser currentUser;
    private final List<DemoDataListener> demoDataListeners;
    private final EntityManager entityManager;
    private final Clock clock;
    private final AtomicBoolean resetting = new AtomicBoolean();

    DemoBusinessService(
            @Value("${crm.demo.enabled:false}") boolean enabled,
            JdbcClient jdbcClient,
            TenantProvisioningService tenantProvisioningService,
            TenantTransactionRunner tenantTransactionRunner,
            DemoTenantPurge demoTenantPurge,
            UserAccountService userAccountService,
            RoleService roleService,
            TeamService teamService,
            MembershipService membershipService,
            SessionService sessionService,
            CurrentUser currentUser,
            List<DemoDataListener> demoDataListeners,
            EntityManager entityManager,
            Clock clock) {
        this.enabled = enabled;
        this.jdbcClient = jdbcClient;
        this.tenantProvisioningService = tenantProvisioningService;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.demoTenantPurge = demoTenantPurge;
        this.userAccountService = userAccountService;
        this.roleService = roleService;
        this.teamService = teamService;
        this.membershipService = membershipService;
        this.sessionService = sessionService;
        this.currentUser = currentUser;
        this.demoDataListeners = demoDataListeners;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    private static Member member(DemoRole role, Optional<String> team, String kind) {
        return new Member(role.email(), role.displayName(), role.roleName(), team, kind);
    }

    /** Whether the landing page offers the demo. */
    public boolean enabled() {
        return enabled;
    }

    /** The member a visitor becomes for this role; empty when the demo is off or not made yet. */
    public Optional<DemoAccount> account(DemoRole role) {
        if (!enabled) {
            return Optional.empty();
        }
        return findBusiness()
                .flatMap(tenantId -> userAccountService
                        .findIdByEmail(role.email())
                        .map(userId -> new DemoAccount(userId, tenantId)));
    }

    /** Who signs in and where. */
    public record DemoAccount(UUID userId, UUID tenantId) {}

    /** At start: makes the demo business when it is missing or has never been filled. */
    void ensureBusiness() {
        if (!enabled) {
            return;
        }
        boolean filled = findBusiness()
                .map(tenantId -> jdbcClient
                        .sql("select exists(select 1 from tenant_memberships where tenant_id = ?)")
                        .param(tenantId)
                        .query(Boolean.class)
                        .single())
                .orElse(false);
        if (!filled) {
            reset();
        }
    }

    /**
     * Deletes everything in the demo business and makes it again, in one transaction, so visitors never see it half
     * made: its settings, teams and members, then the records of every DemoDataListener, written as its Admin.
     * Sessions stay: the members come back with the same users. A reset that is already running is not started twice.
     * Returns whether it ran.
     */
    public boolean reset() {
        if (!enabled || !resetting.compareAndSet(false, true)) {
            return false;
        }
        Optional<UUID> previousUser = currentUser.userId();
        Optional<CurrentMember> previousMember = currentUser.member();
        try {
            Map<Member, UUID> users = users();
            UUID tenantId =
                    findBusiness().orElseGet(() -> tenantProvisioningService.openDemoTenant(BUSINESS_NAME, id -> id));
            // The Admin who asked is a member only again once the members are made: the settings are nobody's
            CurrentUser.clear();
            tenantTransactionRunner.inTenant(tenantId, () -> {
                rebuild(tenantId, users);
                return null;
            });
            log.info("Demo business made again");
            return true;
        } finally {
            previousUser.ifPresentOrElse(user -> CurrentUser.bind(user, previousMember), CurrentUser::clear);
            resetting.set(false);
        }
    }

    private void rebuild(UUID tenantId, Map<Member, UUID> users) {
        demoTenantPurge.purge(tenantId);
        tenantProvisioningService.provisionAgain(tenantId, BUSINESS_NAME);
        Map<String, UUID> roleIds = roleService.findRoleIdsByName();
        Map<String, UUID> teams = new HashMap<>();
        DemoData data = new DemoData(tenantId, LocalDate.now(clock.withZone(ZONE)), ZONE, this::actAs);
        for (Member member : MEMBERS) {
            Optional<UUID> team = member.team().map(name -> teams.computeIfAbsent(name, teamService::seed));
            UUID userId = users.get(member);
            membershipService.addMember(userId, roleIds.get(member.roleName()), team, MembershipStatus.ACTIVE);
            data.add(member.kind(), userId);
            if (!member.kind().equals(DemoData.ADMIN)) {
                data.add(DemoData.WORKER, userId);
            }
        }
        entityManager.flush();
        UUID adminId = data.id(DemoData.ADMIN);
        CurrentUser.bind(adminId, Optional.of(memberHere(adminId)));
        demoDataListeners.forEach(listener -> listener.makeDemoData(data));
        // Written while the Admin is bound: the entity listener fills created_by from it
        entityManager.flush();
    }

    /** Runs work as another demo member inside the reset, then binds whoever was bound before again. */
    private void actAs(UUID userId, Runnable work) {
        UUID before = currentUser.userId().orElseThrow();
        Optional<CurrentMember> beforeMember = currentUser.member();
        CurrentUser.bind(userId, Optional.of(memberHere(userId)));
        try {
            work.run();
            // Flushed while this member is bound, so created_by names them
            entityManager.flush();
        } finally {
            CurrentUser.bind(before, beforeMember);
        }
    }

    private CurrentMember memberHere(UUID userId) {
        return sessionService
                .memberInThisTransaction(userId)
                .orElseThrow(() -> new IllegalStateException("A demo member is missing"));
    }

    /** The demo members' accounts, made when missing. They have no password, so nobody signs in as them. */
    private Map<Member, UUID> users() {
        Map<Member, UUID> users = new HashMap<>();
        for (Member member : MEMBERS) {
            users.put(
                    member,
                    userAccountService
                            .findIdByEmail(member.email())
                            .orElseGet(() ->
                                    userAccountService.createWithoutPassword(member.email(), member.displayName())));
        }
        return users;
    }

    /** Plain SQL on tenants, a platform table without tenant_id. */
    private Optional<UUID> findBusiness() {
        return jdbcClient
                .sql("select id from tenants where demo and deleted_at is null")
                .query(UUID.class)
                .optional();
    }
}
