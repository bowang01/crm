package nz.co.fernwork.crm.messaging.mailbox;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;

/**
 * Which mail of the business mailbox goes on to the inbox (docs/adr/0018). Pure, so the rules can be tested
 * without a server.
 */
final class MailboxRules {

    private static final Pattern ID = Pattern.compile("<[^<>\\s]{1,298}>");

    /** What happens to one INBOX message. */
    enum Inbound {
        KEEP,
        /** A delivery report: the sent email it names bounced. */
        BOUNCE,
        /** No sender, the mailbox itself, spam, automatic or bulk mail. */
        DROP
    }

    private MailboxRules() {}

    static Inbound inbound(FetchedMail mail, String mailboxAddress) {
        if (mail.bounce().isPresent()) {
            return Inbound.BOUNCE;
        }
        if (mail.fromEmail().isEmpty()
                || mail.fromEmail().get().equals(mailboxAddress)
                || mail.spam()
                || mail.automatic()
                || mail.bulk()) {
            return Inbound.DROP;
        }
        return Inbound.KEEP;
    }

    /** A message of the Sent folder that went to somebody (a draft-like copy without recipients does not). */
    static boolean writtenByMailbox(FetchedMail mail, String mailboxAddress) {
        return mail.to().stream().anyMatch(address -> !address.equals(mailboxAddress))
                || mail.cc().stream().anyMatch(address -> !address.equals(mailboxAddress));
    }

    /** The Message-IDs a delivery report names, those that look like ids. */
    static List<String> reportedIds(FetchedMail mail) {
        return mail.bounce().orElse(List.of()).stream()
                .map(ID::matcher)
                .filter(Matcher::find)
                .map(Matcher::group)
                .distinct()
                .toList();
    }
}
