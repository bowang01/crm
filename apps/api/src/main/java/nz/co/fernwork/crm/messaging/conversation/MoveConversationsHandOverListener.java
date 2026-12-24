package nz.co.fernwork.crm.messaging.conversation;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A handed-over lead, project or customer takes all its conversations to the new owner, whoever had them: a conversation's
 * owner is always its record's (docs/domain-model.md, "Handing over").
 */
@Component
class MoveConversationsHandOverListener implements HandOverListener {

    private final ConversationRepository conversationRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    MoveConversationsHandOverListener(
            ConversationRepository conversationRepository, CurrentUser currentUser, Clock clock) {
        this.conversationRepository = conversationRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handedOver(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<UUID> oldOwnerId,
            UUID newOwnerId,
            Optional<UUID> newTeamId,
            Optional<String> note,
            boolean announce) {
        UUID tenantId = currentUser.requireMember().tenantId();
        UUID teamId = newTeamId.orElse(null);
        if (projectId.isPresent()) {
            conversationRepository.handOverOfProject(tenantId, projectId.get(), newOwnerId, teamId, clock.instant());
        } else if (leadId.isPresent()) {
            conversationRepository.handOverOfLead(tenantId, leadId.get(), newOwnerId, teamId, clock.instant());
        } else {
            conversationRepository.handOverOfCustomer(tenantId, customerId, newOwnerId, teamId, clock.instant());
        }
    }
}
