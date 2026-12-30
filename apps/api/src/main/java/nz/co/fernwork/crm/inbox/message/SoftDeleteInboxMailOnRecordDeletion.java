package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deleting a lead, or a customer (with its projects), soft-deletes the received mail of the conversations
 * linked to it with the record's deletedAt; messaging deletes the conversations themselves. Files of the mail
 * stay, as for other soft deletes (docs/adr/0019).
 */
@Component
class SoftDeleteInboxMailOnRecordDeletion implements LeadDeletionListener, CustomerDeletionListener {

    private final InboxMessageRepository inboxMessageRepository;
    private final CurrentUser currentUser;

    SoftDeleteInboxMailOnRecordDeletion(InboxMessageRepository inboxMessageRepository, CurrentUser currentUser) {
        this.inboxMessageRepository = inboxMessageRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        inboxMessageRepository.deleteForLead(currentUser.requireMember().tenantId(), leadId, deletedAt);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        inboxMessageRepository.deleteForCustomer(currentUser.requireMember().tenantId(), customerId, deletedAt);
    }
}
