package nz.co.fernwork.crm.messaging.signature;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A picture of a member's email signature (docs/adr/0018): PNG or JPG, at most 100 KB, at most two a member. It
 * is sent as an inline part of the email, so it needs no public address.
 */
@Entity
@Table(name = "signature_images")
class SignatureImage extends BaseEntity {

    static final long MAX_BYTES = 100L * 1024;
    static final int MAX_PER_MEMBER = 2;
    static final Set<String> TYPES = Set.of("image/png", "image/jpeg");

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "content_type", nullable = false, length = 100, updatable = false)
    private String contentType;

    @Column(name = "size_bytes", nullable = false, updatable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, length = 500, updatable = false)
    private String storageKey;

    protected SignatureImage() {}

    /** FILE_TYPE_NOT_ALLOWED for other types, FILE_TOO_LARGE above 100 KB, CONFLICT past two pictures. */
    static void check(String contentType, long size, long picturesSoFar) {
        if (!TYPES.contains(contentType)) {
            throw new CrmException(ErrorCode.FILE_TYPE_NOT_ALLOWED, "A signature picture is PNG or JPG");
        }
        if (size > MAX_BYTES) {
            throw new CrmException(ErrorCode.FILE_TOO_LARGE, "A signature picture is at most 100 KB");
        }
        if (picturesSoFar >= MAX_PER_MEMBER) {
            throw new CrmException(ErrorCode.CONFLICT, "A signature has at most two pictures");
        }
    }

    static SignatureImage of(UUID userId, String contentType, long size, String storageKey) {
        SignatureImage image = new SignatureImage();
        image.userId = userId;
        image.contentType = contentType;
        image.sizeBytes = size;
        image.storageKey = storageKey;
        return image;
    }

    void remove(Instant now) {
        markDeleted(now);
    }

    UUID getUserId() {
        return userId;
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
}
