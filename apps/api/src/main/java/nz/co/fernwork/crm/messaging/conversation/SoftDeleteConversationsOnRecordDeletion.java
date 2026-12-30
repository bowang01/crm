package nz.co.fernwork.crm.messaging.conversation;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deleting a lead, or a customer (with its projects), soft-deletes the conversations linked to it with the
 * record's deletedAt, like its activities: otherwise they stay in the owner's list, linked to a record nobody
 * can open (docs/domain-model.md, "Deleting"). The inbox deletes their received mail the same way.
 */
@Component
class SoftDeleteConversationsOnRecordDeletion implements LeadDeletionListener, CustomerDeletionListener {

    private final ConversationRepository conversationRepository;
    private final CurrentUser currentUser;

    SoftDeleteConversationsOnRecordDeletion(ConversationRepository conversationRepository, CurrentUser currentUser) {
        this.conversationRepository = conversationRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        conversationRepository.deleteForLead(currentUser.requireMember().tenantId(), leadId, deletedAt);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        conversationRepository.deleteForCustomer(currentUser.requireMember().tenantId(), customerId, deletedAt);
    }
}
