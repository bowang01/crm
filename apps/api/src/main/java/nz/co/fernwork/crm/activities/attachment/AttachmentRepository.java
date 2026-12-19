package nz.co.fernwork.crm.activities.attachment;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface AttachmentRepository extends Repository<Attachment, UUID> {

    Attachment save(Attachment attachment);

    /** The attachment; access is checked by the caller. */
    @Query("select attachment from Attachment attachment where attachment.id = :id")
    Optional<Attachment> findById(UUID id);

    /** Soft-deletes the attachments of a deleted lead with the lead's deletedAt, whoever uploaded them. Native. */
    @Modifying
    @Query(value = """
            update attachments set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);

    /** Soft-deletes the attachments of a deleted customer that belong to no lead, whoever uploaded them. Native. */
    @Modifying
    @Query(value = """
            update attachments set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and deleted_at is null
            """, nativeQuery = true)
    int deleteForCustomer(UUID tenantId, UUID customerId, Instant deletedAt);

    /** Links the attachments of a won lead to its project, whoever uploaded them. Native. */
    @Modifying
    @Query(value = """
            update attachments set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    void flush();
}
