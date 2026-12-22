package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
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

    void flush();
}
