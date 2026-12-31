package nz.co.fernwork.crm.sales.quote;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Winning a lead links its quotes to the new project as well, also those colleagues made
 * (docs/domain-model.md, "Winning"). They stay on the lead too.
 */
@Component
class LinkQuotesLeadWonListener implements LeadWonListener {

    private final QuoteRepository quoteRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    LinkQuotesLeadWonListener(QuoteRepository quoteRepository, CurrentUser currentUser, Clock clock) {
        this.quoteRepository = quoteRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadWon(UUID leadId, UUID projectId) {
        quoteRepository.linkToProject(currentUser.requireMember().tenantId(), leadId, projectId, clock.instant());
    }
}
