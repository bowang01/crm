package nz.co.fernwork.crm.messaging.conversation;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** A won lead's conversations are linked to its project as well, like the rest of its work. */
@Component
class LinkConversationsLeadWonListener implements LeadWonListener {

    private final ConversationRepository conversationRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    LinkConversationsLeadWonListener(
            ConversationRepository conversationRepository, CurrentUser currentUser, Clock clock) {
        this.conversationRepository = conversationRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadWon(UUID leadId, UUID projectId) {
        conversationRepository.linkToProject(
                currentUser.requireMember().tenantId(), leadId, projectId, clock.instant());
    }
}
