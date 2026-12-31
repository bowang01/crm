package nz.co.fernwork.crm.tenancy.role;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.role.dto.CreateRoleRequest;
import nz.co.fernwork.crm.tenancy.role.dto.RoleResponse;
import nz.co.fernwork.crm.tenancy.role.dto.UpdateRoleRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages the roles of the current tenant (docs/domain-model.md, "Members, teams and roles"). Only an admin changes
 * them; members who manage members read them, to give one to a member.
 */
@Service
public class RoleService {

    private static final String ROLES_TABLE = "roles";

    private final RoleRepository roleRepository;
    private final EntityManager entityManager;
    private final CurrentUser currentUser;
    private final AuditLogService auditLogService;
    private final Clock clock;

    RoleService(
            RoleRepository roleRepository,
            EntityManager entityManager,
            CurrentUser currentUser,
            AuditLogService auditLogService,
            Clock clock) {
        this.roleRepository = roleRepository;
        this.entityManager = entityManager;
        this.currentUser = currentUser;
        this.auditLogService = auditLogService;
        this.clock = clock;
    }

    /** In the order they were made, so the default roles come first; admins and members who manage members. */
    @Transactional(readOnly = true)
    public PageResponse<RoleResponse> list(PageParams page) {
        currentUser.require(Permission.MANAGE_MEMBERS);
        var items =
                entityManager.createQuery("select role from Role role order by role.createdAt, role.id", Role.class);
        var count = entityManager.createQuery("select count(role) from Role role", Long.class);
        PageResponse<Role> rows = PagedQuery.page(items, count, page);
        Map<UUID, Long> counts =
                memberCounts(rows.items().stream().map(Role::getId).toList());
        return new PageResponse<>(
                rows.items().stream()
                        .map(role -> toResponse(role, counts.getOrDefault(role.getId(), 0L)))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional
    public RoleResponse create(CreateRoleRequest request) {
        CurrentMember member = currentUser.requireAdmin();
        String name = request.name().strip();
        if (roleRepository.existsByName(name)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        Role source = roleRepository
                .findById(request.copyFromRoleId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        Role created = roleRepository.save(source.copyAs(name));
        roleRepository.flush();
        auditLogService.recordPermissionChange(
                member.userId(),
                ROLES_TABLE,
                created.getId(),
                List.of("name", "scope", "createScope", "handOverScope", "permissions"));
        return toResponse(created, 0L);
    }

    /** Locks the role, so nobody is given it while it changes. FORBIDDEN for Admin. */
    @Transactional
    public RoleResponse update(UUID id, UpdateRoleRequest request) {
        CurrentMember member = currentUser.requireAdmin();
        Role role = roleRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        role.checkVersion(request.version());
        String name = request.name().strip();
        if (roleRepository.existsByNameOtherThan(name, id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        EnumSet<Permission> permissions = request.permissions().isEmpty()
                ? EnumSet.noneOf(Permission.class)
                : EnumSet.copyOf(request.permissions());
        List<String> changed =
                role.change(name, request.scope(), request.createScope(), request.handOverScope(), permissions);
        roleRepository.flush();
        if (!changed.isEmpty()) {
            auditLogService.recordPermissionChange(member.userId(), ROLES_TABLE, id, changed);
        }
        return toResponse(role, memberCounts(List.of(id)).getOrDefault(id, 0L));
    }

    /** IN_USE while any membership has the role, also a deactivated one. FORBIDDEN for Admin. */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireAdmin();
        Role role = roleRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (memberCounts(List.of(id)).getOrDefault(id, 0L) > 0) {
            throw new CrmException(ErrorCode.IN_USE);
        }
        role.delete(clock.instant());
        roleRepository.flush();
        auditLogService.recordDelete(member.userId(), ROLES_TABLE, id);
    }

    /** What decides who may give a role to a member. */
    public record RoleFacts(
            UUID id,
            boolean admin,
            AccessScope scope,
            AccessScope createScope,
            HandOverScope handOverScope,
            Set<Permission> permissions) {

        public RoleFacts {
            permissions = Set.copyOf(permissions);
        }

        static RoleFacts of(Role role) {
            return new RoleFacts(
                    role.getId(),
                    role.isAdmin(),
                    role.getScope(),
                    role.getCreateScope(),
                    role.getHandOverScope(),
                    role.getPermissions());
        }
    }

    /**
     * The role, locked for share while a member is given it, so it is not deleted meanwhile (docs/architecture.md,
     * lock order: the membership first, then its role). Empty when it does not exist in the tenant.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RoleFacts> lockForMember(UUID id) {
        return roleRepository.findAndLockSharedById(id).map(RoleFacts::of);
    }

    /**
     * Locks the Admin role before a member loses it, so the check that another admin is left and the change happen
     * one at a time (lock order: the membership first, then the role).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockAdministrator() {
        roleRepository.findAndLockAdministrator().orElseThrow(() -> new IllegalStateException("No Admin role"));
    }

    /** The role of the tenant, unlocked: what a member holds now, to compare before a change. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<RoleFacts> find(UUID id) {
        return roleRepository.findById(id).map(RoleFacts::of);
    }

    /** The roles a new tenant starts with (docs/domain-model.md). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createDefaultRoles() {
        roleRepository.save(Role.salesRep());
        roleRepository.save(Role.manager());
        roleRepository.save(Role.administrator());
    }

    /** The fixed Admin role of the current tenant, found by its admin flag, not by its name. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID administratorRoleId() {
        return roleRepository.findAdministratorId().orElseThrow(() -> new IllegalStateException("No Admin role"));
    }

    /** Role ids by name, for setting up members. */
    @Transactional(readOnly = true)
    public Map<String, UUID> findRoleIdsByName() {
        return roleRepository.findAll().stream().collect(Collectors.toMap(Role::getName, Role::getId, (a, b) -> a));
    }

    /** Memberships per role, deactivated ones included: a role they hold cannot be deleted. */
    private Map<UUID, Long> memberCounts(List<UUID> roleIds) {
        if (roleIds.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery(
                        "select membership.roleId, count(membership) from TenantMembership membership"
                                + " where membership.roleId in :ids group by membership.roleId",
                        Object[].class)
                .setParameter("ids", roleIds)
                .getResultList()
                .stream()
                .collect(Collectors.toMap(row -> (UUID) row[0], row -> (Long) row[1]));
    }

    private static RoleResponse toResponse(Role role, long memberCount) {
        return new RoleResponse(
                role.getId(),
                role.getName(),
                role.isAdmin(),
                role.getScope(),
                role.getCreateScope(),
                role.getHandOverScope(),
                role.getPermissions().stream().sorted().toList(),
                memberCount,
                role.getVersion());
    }
}
