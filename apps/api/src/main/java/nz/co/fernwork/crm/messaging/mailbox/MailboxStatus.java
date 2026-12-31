package nz.co.fernwork.crm.messaging.mailbox;

/** Whether the business mailbox works (docs/adr/0018). */
public enum MailboxStatus {
    ACTIVE,
    /** The server refused the password: nothing is read or sent until a member enters a new one. */
    NEEDS_RECONNECT
}
