package nz.co.fernwork.crm.sales.quote;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deleting a lead soft-deletes its quotes and their lines with the lead's deletedAt, also those colleagues
 * made (docs/domain-model.md, "Deleting"). Their numbers stay taken.
 */
@Component
class SoftDeleteQuotesLeadDeletionListener implements LeadDeletionListener {

    private final QuoteRepository quoteRepository;
    private final QuoteLineRepository quoteLineRepository;
    private final CurrentUser currentUser;

    SoftDeleteQuotesLeadDeletionListener(
            QuoteRepository quoteRepository, QuoteLineRepository quoteLineRepository, CurrentUser currentUser) {
        this.quoteRepository = quoteRepository;
        this.quoteLineRepository = quoteLineRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        UUID tenantId = currentUser.requireMember().tenantId();
        quoteLineRepository.deleteForLead(tenantId, leadId, deletedAt);
        quoteRepository.deleteForLead(tenantId, leadId, deletedAt);
    }
}
