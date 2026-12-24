package nz.co.fernwork.crm.tenancy.auth;

import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse;
import nz.co.fernwork.crm.tenancy.member.MembershipStatus;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads for the session. They run inside {@link nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner}, which binds the tenant before
 * the transaction starts.
 */
@Component
class SessionQueries {

    private final EntityManager entityManager;

    SessionQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** The user's active membership in the bound tenant, if the tenant may be entered. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    Optional<MemberRow> findActiveMember(UUID userId) {
        return entityManager
                .createQuery("""
                        select new nz.co.fernwork.crm.tenancy.auth.MemberRow(
                            membership.userId, tenant.id, tenant.name, tenant.timeZone, tenant.currency, tenant.locale,
                            role.id, role.name, role.admin, role.scope, role.createScope, role.handOverScope,
                            role.canUsePool, role.canUseCampaigns, role.canCorrectStage, role.canDelete,
                            role.canManageSettings, role.canManageMembers, role.canUseInbox, role.canCreateInvoices,
                            role.canRecordPayments,
                            membership.teamId, team.id, team.name, membership.acceptingWork)
                        from TenantMembership membership
                        join Tenant tenant on tenant.id = membership.tenantId
                        join Role role on role.id = membership.roleId
                        left join Team team on team.id = membership.teamId
                        where membership.userId = :userId and membership.status = :active
                          and tenant.deletedAt is null and tenant.status <> :suspended
                        """, MemberRow.class)
                .setParameter("userId", userId)
                .setParameter("active", MembershipStatus.ACTIVE)
                .setParameter("suspended", TenantStatus.SUSPENDED)
                .getResultStream()
                .findFirst();
    }

    /**
     * The tenants the user may enter. Runs across tenants: the reviewed exception of
     * docs/architecture.md, because no tenant is known yet. The join on Role is not selected from: its
     * soft-delete filter leaves out memberships whose role was deleted.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<SessionResponse.TenantOption> findTenantOptions(UUID userId) {
        return entityManager
                .createQuery("""
                        select new nz.co.fernwork.crm.tenancy.auth.dto.SessionResponse$TenantOption(tenant.id, tenant.name)
                        from TenantMembership membership
                        join Tenant tenant on tenant.id = membership.tenantId
                        join Role role on role.id = membership.roleId
                        where membership.userId = :userId and membership.status = :active
                          and tenant.deletedAt is null and tenant.status <> :suspended
                        order by tenant.name
                        """, SessionResponse.TenantOption.class)
                .setParameter("userId", userId)
                .setParameter("active", MembershipStatus.ACTIVE)
                .setParameter("suspended", TenantStatus.SUSPENDED)
                .getResultList();
    }
}
