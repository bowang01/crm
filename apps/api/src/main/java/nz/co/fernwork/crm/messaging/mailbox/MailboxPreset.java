package nz.co.fernwork.crm.messaging.mailbox;

/** Which servers a business mailbox uses (docs/adr/0018). */
public enum MailboxPreset {
    /** Gmail and Google Workspace: imap.gmail.com and smtp.gmail.com, both TLS. Gmail files sent mail itself. */
    GMAIL,
    /** Any other mail host; the member enters its servers. */
    OTHER;

    /** Whether the CRM must put a copy of sent mail in the Sent folder itself. */
    boolean needsSentCopy() {
        return this == OTHER;
    }
}
