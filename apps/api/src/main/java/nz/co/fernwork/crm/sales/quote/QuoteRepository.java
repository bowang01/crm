package nz.co.fernwork.crm.sales.quote;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface QuoteRepository extends Repository<Quote, UUID> {

    Quote save(Quote quote);

    /** The quote locked for a status change. Access goes through its lead, checked by the caller. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select quote from Quote quote where quote.id = :id")
    Optional<Quote> findAndLockById(UUID id);

    /**
     * Whether a quote of the tenant already has this number, also a deleted one: numbers never repeat.
     * Native, so the soft-delete filter does not hide deleted quotes; the tenant is written here.
     */
    @Query(value = """
            select exists(select 1 from quotes where tenant_id = :tenantId and quote_number = :number)
            """, nativeQuery = true)
    boolean existsNumber(UUID tenantId, String number);

    /** Soft-deletes the quotes of a deleted lead with the lead's deletedAt, whoever made them. Native. */
    @Modifying
    @Query(value = """
            update quotes set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);

    /** Links the quotes of a won lead to its project, whoever made them. Native; the tenant is written here. */
    @Modifying
    @Query(value = """
            update quotes set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    /** Whether no quote of the lead was made after this one (the newest has the latest createdAt, then the biggest id). */
    @Query("""
            select count(other) = 0 from Quote other
            where other.leadId = :leadId and other.id <> :id
              and (other.createdAt > :createdAt or (other.createdAt = :createdAt and other.id > :id))
            """)
    boolean isNewestOfLead(UUID leadId, UUID id, Instant createdAt);

    void flush();
}
