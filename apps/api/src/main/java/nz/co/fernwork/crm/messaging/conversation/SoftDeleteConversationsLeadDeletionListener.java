package nz.co.fernwork.crm.messaging.conversation;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deleting a lead soft-deletes the conversations linked to it with the lead's deletedAt, like its activities:
 * otherwise they stay in the owner's list, linked to a record nobody can open (docs/domain-model.md,
 * "Deleting"). The inbox deletes their received mail the same way.
 */
@Component
class SoftDeleteConversationsLeadDeletionListener implements LeadDeletionListener {

    private final ConversationRepository conversationRepository;
    private final CurrentUser currentUser;

    SoftDeleteConversationsLeadDeletionListener(
            ConversationRepository conversationRepository, CurrentUser currentUser) {
        this.conversationRepository = conversationRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        conversationRepository.deleteForLead(currentUser.requireMember().tenantId(), leadId, deletedAt);
    }
}
