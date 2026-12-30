package nz.co.fernwork.crm.inbox.live;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What changed in a tenant's inbox (docs/adr/0018): only the kind and the conversation, never who wrote or what.
 * The browser reloads through the normal endpoints, which apply the visibility rules.
 */
public record InboxEvent(Type type, Optional<UUID> conversationId) {

    public enum Type {
        /** A message arrived in the conversation. */
        MESSAGE,
        /** Conversations were read, linked or deleted. */
        CHANGED
    }

    static InboxEvent message(UUID conversationId) {
        return new InboxEvent(Type.MESSAGE, Optional.of(conversationId));
    }

    static InboxEvent changed() {
        return new InboxEvent(Type.CHANGED, Optional.empty());
    }

    /** The data of the event as the browser reads it. */
    Map<String, String> data() {
        return conversationId
                .map(id -> Map.of("type", type.name(), "conversationId", id.toString()))
                .orElseGet(() -> Map.of("type", type.name()));
    }
}
