package nz.co.fernwork.crm.tenancy.member;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MembershipRepository extends Repository<TenantMembership, UUID> {

    TenantMembership save(TenantMembership membership);

    /**
     * The active membership of the user, locked for share while a record is given to them, so they are
     * not deactivated or moved to another team before the record is written.
     */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select m from TenantMembership m where m.userId = :userId and m.status = :status")
    Optional<TenantMembership> findAndLockSharedByUserId(UUID userId, MembershipStatus status);

    /** The membership of the user in this status, locked for a change. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from TenantMembership m where m.userId = :userId and m.status = :status")
    Optional<TenantMembership> findAndLockByUserId(UUID userId, MembershipStatus status);

    /** Active members with the fixed Admin role and an active account, besides this user. */
    @Query("select count(m) from TenantMembership m join Role role on role.id = m.roleId"
            + " join UserAccount account on account.id = m.userId"
            + " where role.admin = true and m.status = :status and account.active = true and m.userId <> :userId")
    long countAdminsOtherThan(UUID userId, MembershipStatus status);

    /** The user's membership in the tenant, whatever its status; not locked. */
    @Query("select m from TenantMembership m where m.userId = :userId")
    Optional<TenantMembership> findAnyByUserId(UUID userId);

    /** The user's membership in the tenant, whatever its status, locked for a change. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from TenantMembership m where m.userId = :userId")
    Optional<TenantMembership> findAndLockAnyByUserId(UUID userId);

    /**
     * Brings back the user's cancelled invitation as a new one with this role (docs/adr/0022-member-invitations.md).
     * (tenant_id, user_id) is unique over deleted rows too, so a second invitation reuses the row. Reviewed exception
     * (docs/architecture.md): plain SQL past the soft-delete filter, with the tenant condition written out. Returns
     * the number of rows brought back: 0 or 1.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update tenant_memberships
               set deleted_at = null, status = 'INVITED', role_id = :roleId, team_id = :teamId, accepting_work = true,
                   updated_at = :now, version = version + 1
             where tenant_id = :tenantId and user_id = :userId and deleted_at is not null
            """, nativeQuery = true)
    int restoreAsInvited(UUID tenantId, UUID userId, UUID roleId, UUID teamId, Instant now);

    void flush();

    /** Without the version, so a sign-in never conflicts with an admin editing the membership. */
    @Modifying(flushAutomatically = true)
    @Query("update TenantMembership m set m.lastAccessedAt = :now where m.userId = :userId and m.tenantId = :tenantId")
    int recordTenantEntered(UUID userId, UUID tenantId, Instant now);
}
