package nz.co.fernwork.crm.messaging.mailbox;

/**
 * How a connection to a mail server is encrypted (docs/adr/0018). There is no plain choice: a server that offers
 * neither is refused.
 */
public enum MailSecurity {
    /** Encrypted from the first byte (IMAP 993, SMTP 465). */
    TLS,
    /** Plain connect, then STARTTLS, which must succeed (IMAP 143, SMTP 587). */
    STARTTLS
}
