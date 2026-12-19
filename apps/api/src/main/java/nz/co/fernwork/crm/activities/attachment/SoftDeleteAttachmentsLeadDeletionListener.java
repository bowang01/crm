package nz.co.fernwork.crm.activities.attachment;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a lead soft-deletes its attachments with the lead's deletedAt, also those colleagues uploaded (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteAttachmentsLeadDeletionListener implements LeadDeletionListener {

    private final AttachmentRepository attachmentRepository;
    private final CurrentUser currentUser;

    SoftDeleteAttachmentsLeadDeletionListener(AttachmentRepository attachmentRepository, CurrentUser currentUser) {
        this.attachmentRepository = attachmentRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        attachmentRepository.deleteForLead(currentUser.requireMember().tenantId(), leadId, deletedAt);
    }
}
