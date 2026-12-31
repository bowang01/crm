package nz.co.fernwork.crm.sales.lead;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface LeadStageHistoryRepository extends Repository<LeadStageHistory, UUID> {

    LeadStageHistory save(LeadStageHistory history);

    /** Soft-deletes the history of a deleted lead with the lead's deletedAt. Native, so the tenant is written here. */
    @Modifying
    @Query(value = """
            update lead_stage_history set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);
}
