package nz.co.fernwork.crm.pool.spi;

import java.util.UUID;
import nz.co.fernwork.crm.pool.PoolIntakeService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What the inbox needs from the pool: an enquiry that arrived as mail to the address of a platform source. */
@Service
public class PoolMailIntakeService {

    private final PoolIntakeService poolIntakeService;

    PoolMailIntakeService(PoolIntakeService poolIntakeService) {
        this.poolIntakeService = poolIntakeService;
    }

    /** Stores the enquiry; false when the source is hidden or gone. */
    /* Stores the enquiry in the tenant's transaction that the caller runs (docs/adr/0007-email-sms-and-inbox.md). */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean accept(UUID sourceId, String name, String email, String detail, String message) {
        return poolIntakeService.storeFromMail(sourceId, name, email, detail, message);
    }
}
