package nz.co.fernwork.crm.delivery.checklist;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * The checklist of a project and its sign-off by the customer (docs/domain-model.md, "Checklist and sign-off").
 * It follows its project for access. Once signed it cannot change until it is opened again.
 */
@Entity
@Table(name = "project_checklists")
public class ProjectChecklist extends BaseEntity {

    static final int MAX_ITEMS = 30;
    static final int MAX_NAME = 200;

    @Column(name = "project_id", nullable = false, updatable = false)
    private UUID projectId;

    @Column(name = "signed_at")
    private Instant signedAt;

    @Column(name = "signer_name", length = MAX_NAME)
    private String signerName;

    @Column(name = "signed_by_id")
    private UUID signedById;

    @Column(name = "signature_attachment_id")
    private UUID signatureAttachmentId;

    /** Saving the items always changes this, so the row's version moves with the list. */
    @Column(name = "items_changed_at", nullable = false)
    private Instant itemsChangedAt;

    protected ProjectChecklist() {}

    static ProjectChecklist start(UUID projectId, Instant now) {
        ProjectChecklist checklist = new ProjectChecklist();
        checklist.projectId = projectId;
        checklist.itemsChangedAt = now;
        return checklist;
    }

    boolean isSigned() {
        return signedAt != null;
    }

    /** The list is being saved. CONFLICT while the checklist is signed. */
    void itemsSaved(Instant now) {
        if (isSigned()) {
            throw new CrmException(ErrorCode.CONFLICT, "A signed checklist cannot change");
        }
        // The timestamp always moves forward, even when two saves share a clock tick
        itemsChangedAt = now.isAfter(itemsChangedAt) ? now : itemsChangedAt.plusNanos(1_000);
    }

    /**
     * The customer signs: every check must be ticked and there must be at least one. The member collected the
     * signature, kept as the attachment.
     */
    void sign(boolean allDone, String name, UUID collectedBy, UUID attachmentId, Instant now) {
        if (isSigned()) {
            throw new CrmException(ErrorCode.CONFLICT, "The checklist is already signed");
        }
        if (!allDone) {
            throw new CrmException(ErrorCode.CONFLICT, "Every check must be ticked before the customer signs");
        }
        if (name.isBlank() || name.length() > MAX_NAME) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The name of the person signing is needed");
        }
        signedAt = now;
        signerName = name;
        signedById = collectedBy;
        signatureAttachmentId = attachmentId;
    }

    /** Takes the sign-off back; returns the file of the signature. Only who collected it, or an admin. */
    UUID reopen(UUID member, boolean admin) {
        if (!isSigned()) {
            throw new CrmException(ErrorCode.CONFLICT, "The checklist is not signed");
        }
        if (!admin && !signedById.equals(member)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        UUID attachment = signatureAttachmentId;
        signedAt = null;
        signerName = null;
        signedById = null;
        signatureAttachmentId = null;
        return attachment;
    }

    UUID getProjectId() {
        return projectId;
    }

    Optional<Instant> getSignedAt() {
        return Optional.ofNullable(signedAt);
    }

    Optional<String> getSignerName() {
        return Optional.ofNullable(signerName);
    }

    Optional<UUID> getSignedById() {
        return Optional.ofNullable(signedById);
    }

    Optional<UUID> getSignatureAttachmentId() {
        return Optional.ofNullable(signatureAttachmentId);
    }
}
