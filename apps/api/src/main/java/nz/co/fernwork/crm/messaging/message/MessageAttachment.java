package nz.co.fernwork.crm.messaging.message;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A file uploaded for an email (docs/adr/0018). It belongs to the member who uploaded it until it is sent; then
 * it is part of that message. An upload never sent is removed after a day.
 */
@Entity
@Table(name = "message_attachments")
class MessageAttachment extends BaseEntity {

    static final int MAX_FILES = 10;
    static final long MAX_TOTAL_BYTES = 10L * 1024 * 1024;

    @Column(name = "sent_message_id")
    private UUID sentMessageId;

    @Column(name = "file_name", nullable = false, length = 300, updatable = false)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100, updatable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, length = 500, updatable = false)
    private String storageKey;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    protected MessageAttachment() {}

    /** FILE_TOO_LARGE when one file is above the 10 MB an email may carry in all. */
    static void checkSize(long size) {
        if (size > MAX_TOTAL_BYTES) {
            throw new CrmException(ErrorCode.FILE_TOO_LARGE, "An email carries at most 10 MB of files");
        }
    }

    static MessageAttachment upload(
            String fileName, String contentType, long size, String storageKey, UUID ownerId, Optional<UUID> teamId) {
        checkSize(size);
        MessageAttachment attachment = new MessageAttachment();
        attachment.fileName = fileName;
        attachment.contentType = contentType;
        attachment.sizeBytes = size;
        attachment.storageKey = storageKey;
        attachment.ownerId = ownerId;
        attachment.teamId = teamId.orElse(null);
        return attachment;
    }

    /**
     * The files chosen for one email: every id must be an unsent upload of the sender, at most 10 files and 10 MB
     * together. VALIDATION_FAILED, NOT_FOUND or FILE_TOO_LARGE otherwise.
     */
    static void checkChosen(List<UUID> ids, List<MessageAttachment> found, UUID senderId) {
        if (ids.size() > MAX_FILES) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An email carries at most 10 files");
        }
        if (ids.stream().distinct().count() != ids.size()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A file is chosen twice");
        }
        boolean allMine = found.size() == ids.size()
                && found.stream().allMatch(file -> file.ownerId.equals(senderId) && file.sentMessageId == null);
        if (!allMine) {
            throw new CrmException(ErrorCode.NOT_FOUND, "A file was not found or is sent already");
        }
        long total = found.stream().mapToLong(file -> file.sizeBytes).sum();
        if (total > MAX_TOTAL_BYTES) {
            throw new CrmException(ErrorCode.FILE_TOO_LARGE, "An email carries at most 10 MB of files");
        }
    }

    /** Makes the upload part of the sent message; it is kept with the message from now on. */
    void attachTo(UUID messageId) {
        if (sentMessageId != null) {
            throw new CrmException(ErrorCode.CONFLICT, "The file is sent already");
        }
        sentMessageId = messageId;
    }

    /** Removes an upload not sent yet; a sent file stays with its message. */
    void remove(Instant now) {
        if (sentMessageId != null) {
            throw new CrmException(ErrorCode.CONFLICT, "A sent file stays with its email");
        }
        markDeleted(now);
    }

    Optional<UUID> getSentMessageId() {
        return Optional.ofNullable(sentMessageId);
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

    UUID getOwnerId() {
        return ownerId;
    }
}
