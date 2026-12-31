package nz.co.fernwork.crm.compliance.privacyrequest;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface PrivacyRequestRepository extends Repository<PrivacyRequestRecord, UUID> {

    PrivacyRequestRecord save(PrivacyRequestRecord request);

    void flush();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select request from PrivacyRequestRecord request where request.id = :id")
    Optional<PrivacyRequestRecord> findAndLockById(UUID id);

    /** After a purge no request may point at the customer any more (foreign key). Native. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            update privacy_requests set customer_id = null, updated_at = now(), version = version + 1
            where tenant_id = :tenantId and customer_id = :customerId
            """, nativeQuery = true)
    int clearCustomer(UUID tenantId, UUID customerId);
}
