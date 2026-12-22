package nz.co.fernwork.crm.pool.spi;

import java.util.UUID;
import nz.co.fernwork.crm.pool.PoolIntakeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What the inbox needs from the pool: enquiries that arrived as mail to the address of a platform source. */
@Service
public class PoolMailIntakeService {

    private final PoolIntakeService poolIntakeService;

    PoolMailIntakeService(PoolIntakeService poolIntakeService) {
        this.poolIntakeService = poolIntakeService;
    }

    /**
     * Stores the enquiry, linked to the shared conversation the mail was kept in, in the tenant's transaction that
     * the caller runs (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). False when the source is hidden
     * or gone.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean accept(
            UUID sourceId, String name, String email, String detail, String message, UUID conversationId) {
        return poolIntakeService.storeFromMail(sourceId, name, email, detail, message, conversationId);
    }
}
