package nz.co.fernwork.crm.inbox.message;

import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.UnlinkedReplyGuard;
import nz.co.fernwork.crm.pool.spi.PoolConversationService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.stereotype.Component;

/** A conversation an open pool enquiry came from is answered by whoever takes the enquiry, not before. */
@Component
class InboxUnlinkedReplyGuard implements UnlinkedReplyGuard {

    private final PoolConversationService poolConversationService;

    InboxUnlinkedReplyGuard(PoolConversationService poolConversationService) {
        this.poolConversationService = poolConversationService;
    }

    @Override
    public void check(UUID conversationId) {
        if (!poolConversationService
                .conversationsInPool(List.of(conversationId))
                .isEmpty()) {
            throw new CrmException(ErrorCode.CONFLICT, "The conversation belongs to an open pool enquiry");
        }
    }
}
