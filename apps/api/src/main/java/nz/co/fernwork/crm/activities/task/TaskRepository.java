package nz.co.fernwork.crm.activities.task;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.Repository;

interface TaskRepository extends Repository<Task, UUID> {

    Task save(Task task);

    /** The task; access is checked by the caller. */
    @Query("select task from Task task where task.id = :id")
    Optional<Task> findById(UUID id);

    /** The open tasks of the tenant whose reminder time has come and was not sent yet, locked; rows another job holds are skipped. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("select task from Task task where task.status = nz.co.fernwork.crm.activities.task.TaskStatus.OPEN"
            + " and task.remindAt <= :now and task.remindedAt is null order by task.remindAt, task.id")
    List<Task> findDueReminders(Instant now, Limit limit);

    /** Soft-deletes the tasks of a deleted lead with the lead's deletedAt, whoever owns them. Native. */
    @Modifying
    @Query(value = """
            update tasks set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);

    /** Soft-deletes the tasks of a deleted customer that belong to no lead, whoever owns them. Native. */
    @Modifying
    @Query(value = """
            update tasks set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and deleted_at is null
            """, nativeQuery = true)
    int deleteForCustomer(UUID tenantId, UUID customerId, Instant deletedAt);

    /** Links the tasks of a won lead to its project, whoever owns them. Native. */
    @Modifying
    @Query(value = """
            update tasks set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    /** Gives the open tasks of the old owner on a lead to the new owner. Native. */
    @Modifying
    @Query(value = """
            update tasks set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and owner_id = :oldOwnerId
              and status = 'OPEN' and deleted_at is null
            """, nativeQuery = true)
    int handOverOfLead(UUID tenantId, UUID leadId, UUID oldOwnerId, UUID newOwnerId, UUID newTeamId, Instant now);

    /** Gives the open tasks of the old owner on a project, also those from its lead, to the new owner. Native. */
    @Modifying
    @Query(value = """
            update tasks set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1
            where tenant_id = :tenantId and project_id = :projectId and owner_id = :oldOwnerId
              and status = 'OPEN' and deleted_at is null
            """, nativeQuery = true)
    int handOverOfProject(UUID tenantId, UUID projectId, UUID oldOwnerId, UUID newOwnerId, UUID newTeamId, Instant now);

    /** Gives the open tasks of the old owner that belong to the customer itself to the new owner. Native. */
    @Modifying
    @Query(value = """
            update tasks set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and project_id is null
              and owner_id = :oldOwnerId and status = 'OPEN' and deleted_at is null
            """, nativeQuery = true)
    int handOverOfCustomer(
            UUID tenantId, UUID customerId, UUID oldOwnerId, UUID newOwnerId, UUID newTeamId, Instant now);

    void flush();
}
