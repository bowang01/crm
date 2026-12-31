package nz.co.fernwork.crm.activities.meeting;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MeetingRepository extends Repository<Meeting, UUID> {

    Meeting save(Meeting meeting);

    /** The meeting; access is checked by the caller. */
    @Query("select meeting from Meeting meeting where meeting.id = :id")
    Optional<Meeting> findById(UUID id);

    /** The meeting locked, so two results cannot be saved for it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select meeting from Meeting meeting where meeting.id = :id")
    Optional<Meeting> findAndLockById(UUID id);

    /** Soft-deletes the meetings of a deleted lead with the lead's deletedAt, whoever holds them. Native. */
    @Modifying
    @Query(value = """
            update meetings set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1,
                   calendar_sync_state = case when calendar_sync_state = 'NONE' then 'NONE' else 'PENDING' end,
                   calendar_attempts = case when calendar_sync_state = 'NONE' then calendar_attempts else 0 end
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);

    /** Soft-deletes the meetings of a deleted customer that belong to no lead, whoever holds them. Native. */
    @Modifying
    @Query(value = """
            update meetings set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1,
                   calendar_sync_state = case when calendar_sync_state = 'NONE' then 'NONE' else 'PENDING' end,
                   calendar_attempts = case when calendar_sync_state = 'NONE' then calendar_attempts else 0 end
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and deleted_at is null
            """, nativeQuery = true)
    int deleteForCustomer(UUID tenantId, UUID customerId, Instant deletedAt);

    /** Links the meetings of a won lead to its project, whoever holds them. Native. */
    @Modifying
    @Query(value = """
            update meetings set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    /** Gives the planned meetings of the old owner on a lead to the new owner. Native. */
    @Modifying
    @Query(value = """
            update meetings set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1, calendar_sync_state = 'PENDING', calendar_attempts = 0
            where tenant_id = :tenantId and lead_id = :leadId and owner_id = :oldOwnerId
              and done_at is null and deleted_at is null
            """, nativeQuery = true)
    int handOverOfLead(UUID tenantId, UUID leadId, UUID oldOwnerId, UUID newOwnerId, UUID newTeamId, Instant now);

    /** Gives the planned meetings of the old owner on a project, also those from its lead, to the new owner. Native. */
    @Modifying
    @Query(value = """
            update meetings set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1, calendar_sync_state = 'PENDING', calendar_attempts = 0
            where tenant_id = :tenantId and project_id = :projectId and owner_id = :oldOwnerId
              and done_at is null and deleted_at is null
            """, nativeQuery = true)
    int handOverOfProject(UUID tenantId, UUID projectId, UUID oldOwnerId, UUID newOwnerId, UUID newTeamId, Instant now);

    /** Gives the planned meetings of the old owner that belong to the customer itself to the new owner. Native. */
    @Modifying
    @Query(value = """
            update meetings set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1, calendar_sync_state = 'PENDING', calendar_attempts = 0
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and project_id is null
              and owner_id = :oldOwnerId and done_at is null and deleted_at is null
            """, nativeQuery = true)
    int handOverOfCustomer(
            UUID tenantId, UUID customerId, UUID oldOwnerId, UUID newOwnerId, UUID newTeamId, Instant now);

    void flush();
}
