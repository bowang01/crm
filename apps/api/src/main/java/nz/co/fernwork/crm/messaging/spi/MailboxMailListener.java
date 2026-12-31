package nz.co.fernwork.crm.messaging.spi;

import java.util.List;
import java.util.UUID;

/**
 * Takes the mail the business mailbox sync reads (docs/adr/0018); the inbox implements it. The sync has already
 * dropped the mailbox's own mail, spam, automatic and bulk mail, delivery reports, and copies of email the CRM
 * sent. received and written are called outside a transaction and start their own; the seen methods run in the
 * tenant transaction of the sync.
 */
public interface MailboxMailListener {

    /** A message that arrived in INBOX. Safe to repeat: a Message-ID stored before is left alone. */
    void received(UUID tenantId, FetchedMail mail, long uidValidity);

    /** A message from the Sent folder written in the mailbox itself, outside the CRM. Safe to repeat. */
    void written(UUID tenantId, String mailboxAddress, FetchedMail mail, long uidValidity);

    /** INBOX messages read in the CRM and not yet marked read in the mailbox, the oldest first, at most max. */
    List<SeenPending> seenPending(int max);

    /** These were marked read in the mailbox, or their UIDs no longer name them. */
    void seenDone(List<SeenPending> done);

    /** One INBOX message to mark read: where it lies in the folder. */
    record SeenPending(UUID messageId, long uidValidity, long uid) {}
}
