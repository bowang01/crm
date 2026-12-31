package nz.co.fernwork.crm.inbox.live;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Tells the open live inbox streams of a tenant what changed (docs/adr/0018), once the transaction that changed it
 * has committed: nothing is sent for a change that rolled back.
 */
@Component
public class InboxEventPublisher {

    private final InboxEventHub hub;

    InboxEventPublisher(InboxEventHub hub) {
        this.hub = hub;
    }

    /** A message arrived in the conversation, which has this owner when it is linked. */
    public void messageArrived(UUID tenantId, UUID conversationId, Optional<UUID> ownerId) {
        afterCommit(tenantId, InboxEvent.message(conversationId), ownerId);
    }

    /** A conversation was read, linked or deleted, or mail written in the mailbox was added to it. */
    public void changed(UUID tenantId, Optional<UUID> ownerId) {
        afterCommit(tenantId, InboxEvent.changed(), ownerId);
    }

    private void afterCommit(UUID tenantId, InboxEvent event, Optional<UUID> ownerId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            hub.publish(tenantId, event, ownerId);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                hub.publish(tenantId, event, ownerId);
            }
        });
    }
}
