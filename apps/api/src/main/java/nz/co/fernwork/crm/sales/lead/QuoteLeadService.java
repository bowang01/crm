package nz.co.fernwork.crm.sales.lead;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The lead side of quotes (sales.quote): which leads the member may open, and what a new quote changes on
 * its lead. Quotes follow their lead: whoever may open the lead sees all its quotes.
 */
@Service
public class QuoteLeadService {

    private final LeadRepository leadRepository;
    private final LeadStageHistoryRepository leadStageHistoryRepository;
    private final LeadQueries leadQueries;
    private final CustomerService customerService;
    private final SettingsLinkService settingsLinkService;
    private final Clock clock;

    QuoteLeadService(
            LeadRepository leadRepository,
            LeadStageHistoryRepository leadStageHistoryRepository,
            LeadQueries leadQueries,
            CustomerService customerService,
            SettingsLinkService settingsLinkService,
            Clock clock) {
        this.leadRepository = leadRepository;
        this.leadStageHistoryRepository = leadStageHistoryRepository;
        this.leadQueries = leadQueries;
        this.customerService = customerService;
        this.settingsLinkService = settingsLinkService;
        this.clock = clock;
    }

    /** The lead within the member's access scope; empty when it does not exist or cannot be opened. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<QuotedLead> find(UUID leadId) {
        return leadQueries.find(leadId).map(row -> new QuotedLead(row.id(), row.customerId(), row.name()));
    }

    /**
     * Locks an open lead for a new quote, in the lock order of docs/architecture.md: its customer, the lead,
     * then the lead stages (for share). NOT_FOUND outside the access scope; LEAD_CLOSED once it is closed.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public QuotedLead lockForQuote(UUID leadId) {
        UUID customerId =
                leadRepository.findCustomerId(leadId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        boolean customerExists = customerService.lockForLeadChange(customerId);
        Lead lead = leadRepository.findAndLockById(leadId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (lead.isClosed()) {
            throw new CrmException(ErrorCode.LEAD_CLOSED);
        }
        if (!customerExists) {
            throw new CrmException(ErrorCode.CONFLICT, "The customer of the lead was deleted");
        }
        settingsLinkService.lockLeadStages();
        return new QuotedLead(lead.getId(), lead.getCustomerId(), lead.getName());
    }

    /**
     * The quote just written sets the amount of its lead, locked before by lockForQuote, and may move it to
     * the first stage that needs a quote; that move goes into the stage history.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void takeQuote(UUID leadId, BigDecimal totalExclGst) {
        Lead lead = leadRepository.findAndLockById(leadId).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        LeadPipeline pipeline = LeadPipeline.of(settingsLinkService.lockLeadStages());
        lead.takeQuote(pipeline, totalExclGst, clock.instant()).ifPresent(leadStageHistoryRepository::save);
        leadRepository.flush();
    }

    /** The member in charge of the lead; empty when the lead is gone or has no owner. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Optional<UUID> ownerOf(UUID leadId) {
        return leadRepository.findOwnerId(leadId);
    }

    /** A lead a quote belongs to. */
    public record QuotedLead(UUID id, UUID customerId, String name) {}
}
