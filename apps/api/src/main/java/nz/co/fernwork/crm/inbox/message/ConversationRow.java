package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.Mailbox;

/** A conversation as the inbox lists and the thread need it; read with JPQL. */
record ConversationRow(
        UUID id,
        Mailbox mailbox,
        String outsideEmail,
        String outsideName,
        String subject,
        Instant lastMessageAt,
        UUID customerId,
        UUID leadId,
        UUID projectId,
        UUID ownerId,
        UUID teamId) {

    boolean linked() {
        return customerId != null;
    }
}
