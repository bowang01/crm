package nz.co.fernwork.crm.messaging.conversation;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ConversationRepository extends Repository<Conversation, UUID> {

    Conversation save(Conversation conversation);

    Optional<Conversation> findById(UUID id);

    /** Locked while a message is added or it is linked; after the customer and the lead or project. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select conversation from Conversation conversation where conversation.id = :id")
    Optional<Conversation> findAndLockById(UUID id);

    /** Soft-deletes the conversations of a deleted lead with its deletedAt, whoever owns them. Native. */
    @Modifying
    @Query(value = """
            update conversations set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);

    /** Soft-deletes the conversations of a deleted customer that belong to no lead. Native. */
    @Modifying
    @Query(value = """
            update conversations set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and deleted_at is null
            """, nativeQuery = true)
    int deleteForCustomer(UUID tenantId, UUID customerId, Instant deletedAt);

    /** Links the conversations of a won lead to its project as well. Native. */
    @Modifying
    @Query(value = """
            update conversations set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    /** Gives the conversations of a lead to its new owner, whoever had them. Native. */
    @Modifying
    @Query(value = """
            update conversations set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int handOverOfLead(UUID tenantId, UUID leadId, UUID newOwnerId, UUID newTeamId, Instant now);

    /** Gives the conversations of a project, also those from its lead, to its new owner. Native. */
    @Modifying
    @Query(value = """
            update conversations set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1
            where tenant_id = :tenantId and project_id = :projectId and deleted_at is null
            """, nativeQuery = true)
    int handOverOfProject(UUID tenantId, UUID projectId, UUID newOwnerId, UUID newTeamId, Instant now);

    /** Gives the conversations of the customer itself (no lead or project) to its new owner. Native. */
    @Modifying
    @Query(value = """
            update conversations set owner_id = :newOwnerId, team_id = :newTeamId, updated_at = :now,
                   version = version + 1
            where tenant_id = :tenantId and customer_id = :customerId and lead_id is null and project_id is null
              and deleted_at is null
            """, nativeQuery = true)
    int handOverOfCustomer(UUID tenantId, UUID customerId, UUID newOwnerId, UUID newTeamId, Instant now);

    void flush();
}
