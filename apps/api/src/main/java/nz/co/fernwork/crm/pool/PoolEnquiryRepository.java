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

    void flush();
}
