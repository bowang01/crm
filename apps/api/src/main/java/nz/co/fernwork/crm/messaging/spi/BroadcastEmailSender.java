package nz.co.fernwork.crm.messaging.spi;

import java.util.UUID;

/** The broadcast stream is separate from the provider's transactional stream. */
public interface BroadcastEmailSender {
    boolean ready();

    boolean local();

    String send(Email email);

    record Email(
            UUID recipientId,
            String fromName,
            String to,
            String replyTo,
            String subject,
            String body,
            String unsubscribeUrl) {}
}
