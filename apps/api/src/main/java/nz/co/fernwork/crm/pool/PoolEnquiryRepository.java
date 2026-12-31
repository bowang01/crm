package nz.co.fernwork.crm.pool;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface PoolEnquiryRepository extends Repository<PoolEnquiry, UUID> {

    PoolEnquiry save(PoolEnquiry enquiry);

    /** Locked for the change, so two members cannot take or discard the same enquiry. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select enquiry from PoolEnquiry enquiry where enquiry.id = :id")
    Optional<PoolEnquiry> findAndLockById(UUID id);

    /**
     * Whether the source already has the lead with this platform id, deleted or not (docs/adr/0013-lead-ad-intake.md).
     * Plain SQL, so the soft-delete filter does not hide a discarded lead; it carries the tenant condition itself.
     */
    @Query(
            value = "select exists (select 1 from pool_enquiries where tenant_id = :tenantId and source_id = :sourceId"
                    + " and external_id = :externalId)",
            nativeQuery = true)
    boolean existsExternal(UUID tenantId, UUID sourceId, String externalId);

    void flush();
}
