package nz.co.fernwork.crm.activities.attachment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/**
 * A file or photo on a customer, and optionally one of its leads or projects (docs/domain-model.md). The
 * content lives in the file storage (docs/adr/0005-file-storage.md); the row holds what the user sees. It
 * follows its lead or project for access, so it has no access-scope filter of its own; owner and team
 * record who uploaded it.
 */
@Entity
@Table(name = "attachments")
public class Attachment extends BaseEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "lead_id", updatable = false)
    private UUID leadId;

    @Column(name = "project_id", updatable = false)
    private UUID projectId;

    @Column(name = "file_name", nullable = false, updatable = false, length = 300)
    private String fileName;

    @Column(name = "content_type", nullable = false, updatable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, updatable = false, length = 500)
    private String storageKey;

    @Column(name = "thumbnail_key", updatable = false, length = 500)
    private String thumbnailKey;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    protected Attachment() {}

    static Attachment upload(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            UploadedFile file,
            String storageKey,
            Optional<String> thumbnailKey,
            UUID ownerId,
            Optional<UUID> teamId) {
        Attachment attachment = new Attachment();
        attachment.customerId = customerId;
        attachment.leadId = leadId.orElse(null);
        attachment.projectId = projectId.orElse(null);
        attachment.fileName = file.fileName();
        attachment.contentType = file.contentType();
        attachment.sizeBytes = file.content().length;
        attachment.storageKey = storageKey;
        attachment.thumbnailKey = thumbnailKey.orElse(null);
        attachment.ownerId = ownerId;
        attachment.teamId = teamId.orElse(null);
        return attachment;
    }

    /** The row is hidden; the content stays in the storage until the privacy purge. */
    void delete(Instant now) {
        markDeleted(now);
    }

    UUID getOwnerId() {
        return ownerId;
    }

    UUID getCustomerId() {
        return customerId;
    }

    Optional<UUID> getLeadId() {
        return Optional.ofNullable(leadId);
    }

    Optional<UUID> getProjectId() {
        return Optional.ofNullable(projectId);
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

    Optional<String> getThumbnailKey() {
        return Optional.ofNullable(thumbnailKey);
    }
}
