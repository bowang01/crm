package nz.co.fernwork.crm.messaging.message;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Winning a lead links its sent messages to the new project as well, also those colleagues sent. */
@Component
class LinkSentMessagesLeadWonListener implements LeadWonListener {

    private final SentMessageRepository sentMessageRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    LinkSentMessagesLeadWonListener(SentMessageRepository sentMessageRepository, CurrentUser currentUser, Clock clock) {
        this.sentMessageRepository = sentMessageRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadWon(UUID leadId, UUID projectId) {
        sentMessageRepository.linkToProject(currentUser.requireMember().tenantId(), leadId, projectId, clock.instant());
    }
}
