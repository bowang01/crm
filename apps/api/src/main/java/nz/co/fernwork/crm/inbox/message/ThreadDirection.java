package nz.co.fernwork.crm.inbox.message;

/** Which side of a conversation a message came from. */
public enum ThreadDirection {
    /** Mail the business received. */
    RECEIVED,
    /** Mail a member sent. */
    SENT,
    /** Mail written in the business mailbox itself, outside the CRM (docs/adr/0018). */
    MAILBOX_SENT
}
