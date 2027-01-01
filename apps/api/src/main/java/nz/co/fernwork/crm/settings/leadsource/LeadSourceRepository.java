package nz.co.fernwork.crm.settings.leadsource;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface LeadSourceRepository extends Repository<LeadSource, UUID> {

    LeadSource save(LeadSource row);

    Optional<LeadSource> findById(UUID id);

    /** Locked against new links while it is deleted ("Settings rows in use", docs/architecture.md). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select source from LeadSource source where source.id = :id")
    Optional<LeadSource> findAndLockById(UUID id);

    /** Compares with lower(), like the unique name index of V3. */
    @Query("select count(source) > 0 from LeadSource source where lower(source.name) = lower(:name)")
    boolean existsByName(String name);

    @Query("select count(source) > 0 from LeadSource source"
            + " where lower(source.name) = lower(:name) and source.id <> :id")
    boolean existsByNameOtherThan(String name, UUID id);

    /** Locked for share while a record links to it, so it is not deleted meanwhile. */
    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query("select source from LeadSource source where source.id = :id")
    Optional<LeadSource> findAndLockSharedById(UUID id);

    /**
     * Sources that give their enquiries to a deactivated member give them to the successor (docs/adr/0023). Native,
     * with the tenant condition written out. Returns the number of sources changed.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update lead_sources set assign_to_user_id = :successorId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and assign_to_user_id = :userId and deleted_at is null
            """, nativeQuery = true)
    int reassign(UUID tenantId, UUID userId, UUID successorId, Instant now);

    void flush();
}
