package nz.co.fernwork.crm.messaging.message;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface MessageAttachmentRepository extends Repository<MessageAttachment, UUID> {

    MessageAttachment save(MessageAttachment attachment);

    Optional<MessageAttachment> findById(UUID id);

    @Query("select file from MessageAttachment file where file.id in :ids")
    List<MessageAttachment> findAllByIds(Collection<UUID> ids);

    /** The files sent with a message, in the order they were uploaded. */
    @Query("select file from MessageAttachment file where file.sentMessageId = :messageId order by file.id")
    List<MessageAttachment> findBySentMessage(UUID messageId);

    /** Uploads never sent, created before the time, oldest first. */
    @Query("select file from MessageAttachment file where file.sentMessageId is null and file.createdAt < :before"
            + " order by file.createdAt, file.id")
    List<MessageAttachment> findUnsentBefore(Instant before, Limit limit);

    void flush();
}
