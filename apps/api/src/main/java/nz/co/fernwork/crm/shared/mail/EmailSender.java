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

    /**
     * Whether a sent email really leaves for its recipient. False for the stand-in used without a provider (local
     * development, tests), which accepts mail and delivers nothing, so callers do not report it as sent.
     */
    default boolean delivers() {
        return true;
    }

    /**
     * An email as the provider needs it: plain text, optionally cleaned HTML with inline pictures (docs/adr/0018),
     * one recipient, attachments and thread headers. The HTML refers to an inline picture as cid:&lt;contentId&gt;.
     */
    record OutgoingEmail(
            String fromName,
            String to,
            Optional<String> replyTo,
            String subject,
            String body,
            List<Attachment> attachments,
            Threading threading,
            Optional<String> html,
            List<InlinePart> inline) {

        /** A plain-text email. */
        public OutgoingEmail(
                String fromName,
                String to,
                Optional<String> replyTo,
                String subject,
                String body,
                List<Attachment> attachments,
                Threading threading) {
            this(fromName, to, replyTo, subject, body, attachments, threading, Optional.empty(), List.of());
        }

        /** An email that starts no thread of its own, such as an invitation. */
        public OutgoingEmail(
                String fromName,
                String to,
                Optional<String> replyTo,
                String subject,
                String body,
                List<Attachment> attachments) {
            this(fromName, to, replyTo, subject, body, attachments, Threading.NONE);
        }
    }

    /**
     * The Message-ID the email is sent with, and for a reply the In-Reply-To and References headers
     * (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). Empty values are left to the provider.
     */
    record Threading(Optional<String> messageId, Optional<String> inReplyTo, List<String> references) {

        public static final Threading NONE = new Threading(Optional.empty(), Optional.empty(), List.of());
    }

    /** A picture shown in the HTML, sent as an inline part with this Content-ID (without the angle brackets). */
    record InlinePart(String contentId, String contentType, byte[] content) {}

    /** A file sent with the email. */
    record Attachment(String name, String contentType, byte[] content) {}
}
