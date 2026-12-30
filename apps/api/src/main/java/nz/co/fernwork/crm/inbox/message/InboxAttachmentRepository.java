package nz.co.fernwork.crm.inbox.message;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface InboxAttachmentRepository extends Repository<InboxAttachment, UUID> {

    InboxAttachment save(InboxAttachment attachment);

    Optional<InboxAttachment> findById(UUID id);

    /** The files of these messages, in the order they came in the mail. */
    @Query("select file from InboxAttachment file where file.inboxMessageId in :messageIds order by file.id")
    List<InboxAttachment> findByMessages(Collection<UUID> messageIds);

    void flush();
}
