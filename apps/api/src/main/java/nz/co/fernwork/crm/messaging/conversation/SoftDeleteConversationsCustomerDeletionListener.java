package nz.co.fernwork.crm.messaging.conversation;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deleting a customer (with its projects) soft-deletes its conversations that belong to no lead, with the
 * customer's deletedAt (docs/domain-model.md, "Deleting"). The inbox deletes their received mail the same way.
 */
@Component
class SoftDeleteConversationsCustomerDeletionListener implements CustomerDeletionListener {

    private final ConversationRepository conversationRepository;
    private final CurrentUser currentUser;

    SoftDeleteConversationsCustomerDeletionListener(
            ConversationRepository conversationRepository, CurrentUser currentUser) {
        this.conversationRepository = conversationRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        conversationRepository.deleteForCustomer(currentUser.requireMember().tenantId(), customerId, deletedAt);
    }
}
