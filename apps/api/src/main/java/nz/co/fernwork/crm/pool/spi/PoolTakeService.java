package nz.co.fernwork.crm.pool.spi;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.pool.PoolService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What the lead service needs from the pool when a lead is created from an enquiry. */
@Service
public class PoolTakeService {

    private final PoolService poolService;

    PoolTakeService(PoolService poolService) {
        this.poolService = poolService;
    }

    /**
     * The enquiry once taken: what the person ticked on the website form about marketing, and the shared-inbox
     * conversation of platform mail, which the new lead takes over.
     */
    public record Taken(boolean consentEmail, boolean consentSms, Optional<UUID> conversationId) {}

    /**
     * What a lead made from an enquiry in one step gets (docs/domain-model.md, "Pool"). enquiryTypeId is the
     * enquiry's, else the source's default; empty when neither names one (the new-lead form is needed then).
     */
    public record EnquiryForLead(
            UUID sourceId,
            Optional<String> sourceDetail,
            Optional<UUID> enquiryTypeId,
            String leadName,
            String personName,
            Optional<String> companyName,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> message) {}

    /**
     * Marks the open enquiry as taken by the lead just written, in the lead's transaction (the lead is flushed
     * first). A member claiming needs the switch "use the pool"; automatic assignment runs only as the member the
     * source assigns to. The lead keeps the source of the enquiry; an enquiry that was taken or discarded meanwhile
     * gives CONFLICT, so the lead is not saved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Taken take(UUID enquiryId, UUID sourceId, UUID leadId, boolean automatic) {
        return poolService.takeForLead(enquiryId, sourceId, leadId, automatic);
    }

    /** Read before the lead is written; take locks the enquiry after it. CONFLICT when it is not open. */
    @Transactional(propagation = Propagation.MANDATORY)
    public EnquiryForLead forLead(UUID enquiryId, boolean automatic) {
        return poolService.forLead(enquiryId, automatic);
    }
}
