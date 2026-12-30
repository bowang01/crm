package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface InboxMessageRepository extends Repository<InboxMessage, UUID> {

    InboxMessage save(InboxMessage message);

    Optional<InboxMessage> findById(UUID id);

    /** Locked while it is saved to a record, so it is saved once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select message from InboxMessage message where message.id = :id")
    Optional<InboxMessage> findAndLockById(UUID id);

    /** The received mail of a conversation, locked while it is filed, marked read or deleted; oldest first. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select message from InboxMessage message where message.conversationId = :conversationId"
            + " order by message.receivedAt, message.id")
    List<InboxMessage> findAndLockByConversationId(UUID conversationId);

    /**
     * Soft-deletes the mail of the conversations linked to a deleted lead, with its deletedAt. Native; the
     * conversations are read whether or not messaging has marked them yet.
     */
    @Modifying
    @Query(value = """
            update inbox_messages set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and deleted_at is null
              and conversation_id in (select id from conversations where tenant_id = :tenantId and lead_id = :leadId)
            """, nativeQuery = true)
    int deleteForLead(UUID tenantId, UUID leadId, Instant deletedAt);

    /** The same for a deleted customer: the mail of its conversations that belong to no lead. Native. */
    @Modifying
    @Query(value = """
            update inbox_messages set deleted_at = :deletedAt, updated_at = :deletedAt, version = version + 1
            where tenant_id = :tenantId and deleted_at is null
              and conversation_id in (select id from conversations
                                      where tenant_id = :tenantId and customer_id = :customerId and lead_id is null)
            """, nativeQuery = true)
    int deleteForCustomer(UUID tenantId, UUID customerId, Instant deletedAt);

    /** The unread mail of a conversation, locked while it is marked read (only these: each may hold HTML). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select message from InboxMessage message where message.conversationId = :conversationId"
            + " and message.readAt is null order by message.receivedAt, message.id")
    List<InboxMessage> findAndLockUnreadByConversationId(UUID conversationId);

    /** The received mail of a conversation not filed yet, locked while it is filed; oldest first. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select message from InboxMessage message where message.conversationId = :conversationId"
            + " and message.activityId is null"
            + " and message.direction = nz.co.fernwork.crm.inbox.message.MailDirection.IN"
            + " order by message.receivedAt, message.id")
    List<InboxMessage> findAndLockUnfiledByConversationId(UUID conversationId);

    /** Mail of the business mailbox read in the CRM and not yet marked read there, oldest first. */
    @Query("select message from InboxMessage message where message.mailboxSeenPending = true"
            + " order by message.receivedAt, message.id")
    List<InboxMessage> findSeenPending(Limit limit);

    @Query("select message from InboxMessage message where message.id in :ids")
    List<InboxMessage> findAllByIds(Collection<UUID> ids);

    void flush();
}
