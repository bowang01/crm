package nz.co.fernwork.crm.messaging.spi;

import java.util.UUID;

/**
 * Asked before a reply is sent in a conversation that has no record (docs/adr/0019); the inbox implements it,
 * because messaging may not read the pool. Throws to refuse; runs in the send transaction with the conversation
 * locked.
 */
public interface UnlinkedReplyGuard {

    void check(UUID conversationId);
}
