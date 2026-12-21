package nz.co.fernwork.crm.shared.mail;

import java.util.List;
import java.util.Optional;

/**
 * Sends one email through an outside provider (docs/adr/0007-email-sms-and-inbox.md). Implementations never
 * log the addresses or the text. Used by the messaging module and, from Sprint 1, by member invitations.
 */
public interface EmailSender {

    /** Hands the email to the provider and returns the id the provider gave it. */
    String send(OutgoingEmail email);

    /** An email as the provider needs it: plain text, one recipient, optional attachments. */
    record OutgoingEmail(
            String fromName,
            String to,
            Optional<String> replyTo,
            String subject,
            String body,
            List<Attachment> attachments) {}

    /** A file sent with the email. */
    record Attachment(String name, String contentType, byte[] content) {}
}
