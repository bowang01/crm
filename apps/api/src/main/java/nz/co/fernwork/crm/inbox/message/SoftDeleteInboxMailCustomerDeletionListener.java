package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deleting a customer (with its projects) soft-deletes the received mail of its conversations that belong to
 * no lead, with the customer's deletedAt; messaging deletes the conversations themselves.
 */
@Component
class SoftDeleteInboxMailCustomerDeletionListener implements CustomerDeletionListener {

    private final InboxMessageRepository inboxMessageRepository;
    private final CurrentUser currentUser;

    SoftDeleteInboxMailCustomerDeletionListener(
            InboxMessageRepository inboxMessageRepository, CurrentUser currentUser) {
        this.inboxMessageRepository = inboxMessageRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        inboxMessageRepository.deleteForCustomer(currentUser.requireMember().tenantId(), customerId, deletedAt);
    }
}
