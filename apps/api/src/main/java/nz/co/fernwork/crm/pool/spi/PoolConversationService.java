package nz.co.fernwork.crm.pool.spi;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.pool.PoolService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the inbox reads about conversations from the pool (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md).
 * Apart from PoolMailIntakeService, because the intake leads to sales (automatic assignment), and sales back to the
 * inbox when a lead takes a conversation over.
 */
@Service
public class PoolConversationService {

    private final PoolService poolService;

    PoolConversationService(PoolService poolService) {
        this.poolService = poolService;
    }

    /** Which of these conversations belong to an enquiry still waiting in the pool. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Set<UUID> conversationsInPool(Collection<UUID> conversationIds) {
        return poolService.conversationsInPool(conversationIds);
    }
}
