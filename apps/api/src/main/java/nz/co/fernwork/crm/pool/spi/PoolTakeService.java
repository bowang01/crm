package nz.co.fernwork.crm.pool.spi;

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

    /** What the person ticked on the website form about marketing. */
    public record FormConsent(boolean email, boolean sms) {}

    /**
     * Marks the open enquiry as taken by the lead just written, in the lead's transaction (the lead is
     * flushed first). The member needs the switch "use the pool"; the lead keeps the source of the
     * enquiry; an enquiry that was taken or discarded meanwhile gives CONFLICT, so the lead is not saved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public FormConsent take(UUID enquiryId, UUID sourceId, UUID leadId) {
        return poolService.takeForLead(enquiryId, sourceId, leadId);
    }
}
