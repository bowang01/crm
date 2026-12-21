package nz.co.fernwork.crm.messaging.spi;

import java.util.UUID;

/** Delivery events from the configured broadcast stream, after webhook authentication. */
public interface BroadcastDeliveryListener {
    void onEvent(UUID recipientId, String messageId, Event event);

    enum Event {
        DELIVERED,
        HARD_BOUNCE,
        SPAM_COMPLAINT
    }
}
