package nz.co.fernwork.crm.tenancy.role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.HandOverScope;

/** A role of one tenant: its access scope and switches. Admin is fixed and can do everything. */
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

    @Column(name = "can_use_pool", nullable = false)
    private boolean canUsePool;

    @Column(name = "can_use_campaigns", nullable = false)
    private boolean canUseCampaigns;

    @Column(name = "can_correct_stage", nullable = false)
    private boolean canCorrectStage;

    @Column(name = "can_delete", nullable = false)
    private boolean canDelete;

    @Column(name = "can_manage_settings", nullable = false)
    private boolean canManageSettings;

    @Column(name = "can_manage_members", nullable = false)
    private boolean canManageMembers;

    @Column(name = "can_use_inbox", nullable = false)
    private boolean canUseInbox;

    @Column(name = "can_create_invoices", nullable = false)
    private boolean canCreateInvoices;

    @Column(name = "can_record_payments", nullable = false)
    private boolean canRecordPayments;

    protected Role() {}

    private Role(String name, boolean admin, AccessScope scope, AccessScope createScope, HandOverScope handOverScope) {
        this.name = name;
        this.admin = admin;
        this.scope = scope;
        this.createScope = createScope;
        this.handOverScope = handOverScope;
    }

    static Role salesRep() {
        Role role = new Role("Sales rep", false, AccessScope.OWN, AccessScope.OWN, HandOverScope.TEAM);
        role.canUsePool = true;
        role.canUseInbox = true;
        role.canUseCampaigns = true;
        role.canDelete = true;
        return role;
    }

    static Role manager() {
        Role role = new Role("Manager", false, AccessScope.TEAM, AccessScope.TEAM, HandOverScope.TEAM);
        role.canUsePool = true;
        role.canUseInbox = true;
        role.canUseCampaigns = true;
        role.canCorrectStage = true;
        role.canDelete = true;
        role.canCreateInvoices = true;
        role.canRecordPayments = true;
        return role;
    }

    static Role administrator() {
        Role role = new Role("Admin", true, AccessScope.ALL, AccessScope.ALL, HandOverScope.ALL);
        role.canUsePool = true;
        role.canUseInbox = true;
        role.canUseCampaigns = true;
        role.canCorrectStage = true;
        role.canDelete = true;
        role.canManageSettings = true;
        role.canManageMembers = true;
        role.canCreateInvoices = true;
        role.canRecordPayments = true;
        return role;
    }

    public String getName() {
        return name;
    }
}
