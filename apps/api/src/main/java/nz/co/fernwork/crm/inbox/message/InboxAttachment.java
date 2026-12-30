package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.FileResponses;

/**
 * A file of a received mail (docs/adr/0019), kept with the checks of ADR 0005 and not scanned for viruses, so it is
 * only downloaded, or previewed when it is a picture or a PDF. It follows its message for access, export and purge.
 */
@Entity
@Table(name = "inbox_attachments")
class InboxAttachment extends BaseEntity {

    @Column(name = "inbox_message_id", nullable = false, updatable = false)
    private UUID inboxMessageId;

    @Column(name = "file_name", nullable = false, length = 300, updatable = false)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100, updatable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, length = 500, updatable = false)
    private String storageKey;

    @Column(name = "content_id", length = 300, updatable = false)
    private String contentId;

    @Column(name = "inline", nullable = false, updatable = false)
    private boolean inline;

    protected InboxAttachment() {}

    static InboxAttachment of(
            UUID inboxMessageId,
            String fileName,
            String contentType,
            long sizeBytes,
            String storageKey,
            Optional<String> contentId,
            boolean inline) {
        InboxAttachment attachment = new InboxAttachment();
        attachment.inboxMessageId = inboxMessageId;
        attachment.fileName = fileName;
        attachment.contentType = contentType;
        attachment.sizeBytes = sizeBytes;
        attachment.storageKey = storageKey;
        attachment.contentId = contentId.orElse(null);
        attachment.inline = inline;
        return attachment;
    }

    /** A picture or a PDF may be shown in the browser; anything else is only downloaded. */
    boolean previewable() {
        return FileResponses.previewable(contentType);
    }

    UUID getInboxMessageId() {
        return inboxMessageId;
    }

    String getFileName() {
        return fileName;
    }

    String getContentType() {
        return contentType;
    }

    long getSizeBytes() {
        return sizeBytes;
    }

    String getStorageKey() {
        return storageKey;
    }

    Optional<String> getContentId() {
        return Optional.ofNullable(contentId);
    }

    boolean isInline() {
        return inline;
    }
}
