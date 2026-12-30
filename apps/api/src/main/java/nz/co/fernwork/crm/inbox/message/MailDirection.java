package nz.co.fernwork.crm.inbox.message;

/** Which way a message of the inbox went (docs/adr/0018). */
public enum MailDirection {
    /** Received. */
    IN,
    /** Written in the business mailbox outside the CRM, read from its Sent folder. */
    OUT
}
