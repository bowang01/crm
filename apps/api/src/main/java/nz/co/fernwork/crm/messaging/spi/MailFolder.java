package nz.co.fernwork.crm.messaging.spi;

/** The folders of the business mailbox the CRM reads (docs/adr/0018). */
public enum MailFolder {
    INBOX,
    /** The folder the server flags \Sent. */
    SENT
}
