package nz.co.fernwork.crm.activities.activity;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ActivityRepository extends Repository<Activity, UUID> {

    Activity save(Activity activity);

    /** The activity; access is checked by the caller (owner or admin). */
    @Query("select activity from Activity activity where activity.id = :id")
    Optional<Activity> findById(UUID id);

    /** Soft-deletes the activities of a deleted lead with the lead's deletedAt, whoever wrote them. Native. */
    @Modifying
    @Query(value = """
            update activities set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);

    /** Soft-deletes the activities of a deleted customer that belong to no lead, whoever wrote them. Native. */
    @Modifying
    @Query(value = """
            update activities set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and deleted_at is null
            """, nativeQuery = true)
    int deleteForCustomer(UUID tenantId, UUID customerId, Instant deletedAt);

    /** Links the activities of a won lead to its project, whoever wrote them. Native. */
    @Modifying
    @Query(value = """
            update activities set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    void flush();
}
