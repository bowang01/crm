package nz.co.fernwork.crm.tenancy.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A role of one tenant: its three reaches and the feature blocks it opens (docs/domain-model.md, "Members, teams and
 * roles"). Admin is fixed and can do everything; its permissions stay empty, because the admin flag allows all.
 */
@Entity
@Table(name = "roles")
public class Role extends BaseEntity {

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "is_admin", nullable = false)
    private boolean admin;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, length = 30)
    private AccessScope scope;

    @Enumerated(EnumType.STRING)
    @Column(name = "create_scope", nullable = false, length = 30)
    private AccessScope createScope;

    @Enumerated(EnumType.STRING)
    @Column(name = "hand_over_scope", nullable = false, length = 30)
    private HandOverScope handOverScope;

    @Enumerated(EnumType.STRING)
    @Column(name = "permissions", nullable = false, length = 40)
    private Set<Permission> permissions = new HashSet<>();

    protected Role() {}

    private Role(
            String name,
            boolean admin,
            AccessScope scope,
            AccessScope createScope,
            HandOverScope handOverScope,
            Set<Permission> permissions) {
        this.name = name;
        this.admin = admin;
        this.scope = scope;
        this.createScope = createScope;
        this.handOverScope = handOverScope;
        this.permissions = new HashSet<>(permissions);
    }

    static Role salesRep() {
        return new Role(
                "Sales rep",
                false,
                AccessScope.OWN,
                AccessScope.OWN,
                HandOverScope.TEAM,
                EnumSet.of(
                        Permission.USE_POOL,
                        Permission.USE_INBOX,
                        Permission.USE_CAMPAIGNS,
                        Permission.DELETE_RECORDS));
    }

    static Role manager() {
        return new Role(
                "Manager",
                false,
                AccessScope.TEAM,
                AccessScope.TEAM,
                HandOverScope.TEAM,
                EnumSet.of(
                        Permission.USE_POOL,
                        Permission.USE_INBOX,
                        Permission.USE_CAMPAIGNS,
                        Permission.CORRECT_STAGE,
                        Permission.DELETE_RECORDS,
                        Permission.CREATE_INVOICES,
                        Permission.RECORD_PAYMENTS));
    }

    static Role administrator() {
        return new Role(
                "Admin", true, AccessScope.ALL, AccessScope.ALL, HandOverScope.ALL, EnumSet.noneOf(Permission.class));
    }

    /** A new role with this name and everything else of this one, so only the differences need a change. */
    Role copyAs(String newName) {
        // The copy of Admin is an ordinary role that may do everything an admin may, but can be changed
        Set<Permission> copied = admin ? EnumSet.allOf(Permission.class) : permissions;
        return new Role(newName, false, scope, createScope, handOverScope, copied);
    }

    /**
     * The name, reaches and permissions; FORBIDDEN for the fixed Admin role. Returns the names of the fields that
     * changed, for the audit log (no values).
     */
    List<String> change(
            String newName,
            AccessScope newScope,
            AccessScope newCreateScope,
            HandOverScope newHandOverScope,
            Set<Permission> newPermissions) {
        requireNotAdmin();
        List<String> changed = new ArrayList<>();
        if (!name.equals(newName)) {
            changed.add("name");
        }
        if (scope != newScope) {
            changed.add("scope");
        }
        if (createScope != newCreateScope) {
            changed.add("createScope");
        }
        if (handOverScope != newHandOverScope) {
            changed.add("handOverScope");
        }
        if (!permissions.equals(newPermissions)) {
            changed.add("permissions");
        }
        name = newName;
        scope = newScope;
        createScope = newCreateScope;
        handOverScope = newHandOverScope;
        permissions = new HashSet<>(newPermissions);
        return List.copyOf(changed);
    }

    /** Soft delete; whether a member still uses the role is checked before. FORBIDDEN for Admin. */
    void delete(Instant now) {
        requireNotAdmin();
        markDeleted(now);
    }

    private void requireNotAdmin() {
        if (admin) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
    }

    public String getName() {
        return name;
    }

    public boolean isAdmin() {
        return admin;
    }

    public AccessScope getScope() {
        return scope;
    }

    public AccessScope getCreateScope() {
        return createScope;
    }

    public HandOverScope getHandOverScope() {
        return handOverScope;
    }

    public Set<Permission> getPermissions() {
        return Set.copyOf(permissions);
    }
}
