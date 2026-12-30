package nz.co.fernwork.crm.inbox.message;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import nz.co.fernwork.crm.inbox.message.InboxMessage.Received;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;
import nz.co.fernwork.crm.shared.mail.EmailHtml;

/**
 * Mail read from the business mailbox (docs/adr/0018): who mail written in the mailbox went to, and the message
 * the inbox stores. Pure, so the rules can be tested without a server.
 */
final class MailboxMail {

    static final int MAX_BODY = 50_000;

    /**
     * The outside address a message from the Sent folder went to: the first To, then Cc, that is neither the
     * mailbox nor a member of the business. Empty for mail among colleagues only.
     */
    static Optional<String> outsideRecipient(FetchedMail mail, String mailboxAddress, Set<String> memberEmails) {
        return Stream.concat(mail.to().stream(), mail.cc().stream())
                .filter(address -> !address.equals(mailboxAddress) && !memberEmails.contains(address))
                .findFirst();
    }

    /**
     * The message as the inbox stores it; fromEmail is required (checked before). Mail without a Message-ID gets
     * one made from where it lies in the mailbox, so reading it again is still recognised.
     */
    static Received received(FetchedMail mail, String fromEmail, String placeId, Instant now) {
        String text =
                mail.headersOnly() && mail.text().isEmpty() ? "" : mail.text().strip();
        if (text.length() > MAX_BODY) {
            text = text.substring(0, MAX_BODY);
        }
        return new Received(
                fromEmail,
                mail.fromName().map(name -> cut(name, 200)),
                mail.subject().map(subject -> cut(subject, 500)),
                text,
                mail.attachmentNames(),
                messageId(mail, placeId),
                mail.date().filter(date -> !date.isAfter(now)).orElse(now),
                MailHeaders.inReplyTo(mail.inReplyTo()),
                MailHeaders.references(mail.references()),
                mail.html().flatMap(EmailHtml::cleanReceived),
                mail.files());
    }

    static String messageId(FetchedMail mail, String placeId) {
        return mail.messageId()
                .filter(id -> id.length() <= MailHeaders.MAX_ID_LENGTH)
                // Only an id of the usual shape goes into References, In-Reply-To and the duplicate check
                .filter(id -> id.matches("<[^<>\\s]+>"))
                .orElse(placeId);
    }

    /** The made-up id of a message without Message-ID: its folder, UIDVALIDITY and UID. */
    static String placeId(String folder, long uidValidity, long uid) {
        return "<" + folder.toLowerCase(java.util.Locale.ROOT) + "." + uidValidity + "." + uid + "@mailbox.invalid>";
    }

    private static String cut(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }
}
