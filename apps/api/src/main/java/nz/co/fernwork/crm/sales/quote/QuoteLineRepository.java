package nz.co.fernwork.crm.sales.quote;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface QuoteLineRepository extends Repository<QuoteLine, UUID> {

    QuoteLine save(QuoteLine line);

    /** Soft-deletes the lines of the quotes of a deleted lead with the lead's deletedAt. Native. */
    @Modifying
    @Query(value = """
            update quote_lines set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and deleted_at is null
            and quote_id in (select id from quotes where tenant_id = :tenantId and lead_id = :leadId)
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);
}
