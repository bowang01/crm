package nz.co.fernwork.crm.messaging.mailbox;

/**
 * Where and how to sign in to a business mailbox. Holds the plain password, so it lives only in memory while a
 * connection is made, and its toString never shows it.
 */
public record MailServerSettings(
        String imapHost,
        int imapPort,
        MailSecurity imapSecurity,
        String smtpHost,
        int smtpPort,
        MailSecurity smtpSecurity,
        String username,
        String password) {

    /** The servers of a preset; OTHER takes the ones the member entered. */
    static MailServerSettings gmail(String username, String password) {
        return new MailServerSettings(
                "imap.gmail.com", 993, MailSecurity.TLS, "smtp.gmail.com", 465, MailSecurity.TLS, username, password);
    }

    @Override
    public String toString() {
        return "MailServerSettings[imap=" + imapHost + ":" + imapPort + ", smtp=" + smtpHost + ":" + smtpPort + "]";
    }
}
