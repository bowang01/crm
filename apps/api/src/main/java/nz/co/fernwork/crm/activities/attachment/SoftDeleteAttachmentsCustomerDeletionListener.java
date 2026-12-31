package nz.co.fernwork.crm.activities.attachment;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a customer soft-deletes its attachments that belong to no lead, with the customer's deletedAt (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteAttachmentsCustomerDeletionListener implements CustomerDeletionListener {

    private final AttachmentRepository attachmentRepository;
    private final CurrentUser currentUser;

    SoftDeleteAttachmentsCustomerDeletionListener(AttachmentRepository attachmentRepository, CurrentUser currentUser) {
        this.attachmentRepository = attachmentRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        attachmentRepository.deleteForCustomer(currentUser.requireMember().tenantId(), customerId, deletedAt);
    }
}
