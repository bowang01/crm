package nz.co.fernwork.crm.tenancy.member;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MembershipRepository extends Repository<TenantMembership, UUID> {

    TenantMembership save(TenantMembership membership);

    /** Without the version, so a sign-in never conflicts with an admin editing the membership. */
    @Modifying(flushAutomatically = true)
    @Query("update TenantMembership m set m.lastAccessedAt = :now where m.userId = :userId and m.tenantId = :tenantId")
    int recordTenantEntered(UUID userId, UUID tenantId, Instant now);
}
