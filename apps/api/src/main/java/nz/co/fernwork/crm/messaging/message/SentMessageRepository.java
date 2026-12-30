package nz.co.fernwork.crm.messaging.message;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface SentMessageRepository extends Repository<SentMessage, UUID> {

    SentMessage save(SentMessage message);

    Optional<SentMessage> findById(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select message from SentMessage message where message.id = :id")
    Optional<SentMessage> findAndLockById(UUID id);

    /** Links the messages of a won lead to its project, whoever sent them. Native. */
    @Modifying
    @Query(value = """
            update sent_messages set project_id = :projectId, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and lead_id = :leadId and deleted_at is null
            """, nativeQuery = true)
    int linkToProject(UUID tenantId, UUID leadId, UUID projectId, Instant now);

    /** Whether the CRM sent the mail with this Message-ID (the copy in the Sent folder is then skipped). */
    boolean existsByInternetMessageId(String internetMessageId);

    /** The sent messages with these Message-IDs, for a delivery report from the business mailbox. */
    List<SentMessage> findByInternetMessageIdIn(List<String> internetMessageIds);

    /** The replies of a conversation sent before it had a record, locked while they are filed; oldest first. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select message from SentMessage message where message.conversationId = :conversationId"
            + " and message.customerId is null order by message.createdAt, message.id")
    List<SentMessage> findAndLockWithoutRecord(UUID conversationId);

    void flush();
}
