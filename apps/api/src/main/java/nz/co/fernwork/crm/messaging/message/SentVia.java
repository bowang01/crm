package nz.co.fernwork.crm.messaging.message;

/** How an email went out (docs/adr/0018). */
public enum SentVia {
    /** From the platform address through Postmark (and every SMS). */
    PLATFORM,
    /** From the business mailbox over SMTP. */
    MAILBOX
}
