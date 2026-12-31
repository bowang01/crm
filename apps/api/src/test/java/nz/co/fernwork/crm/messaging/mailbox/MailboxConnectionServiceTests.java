package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import nz.co.fernwork.crm.messaging.mailbox.dto.ConnectMailboxRequest;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;

class MailboxConnectionServiceTests {

    private static ConnectMailboxRequest gmail(String password) {
        return new ConnectMailboxRequest(
                MailboxPreset.GMAIL,
                " info@acme.co.nz ",
                Optional.empty(),
                password,
                Optional.of("ignored.example.com"),
                Optional.of(1),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    @Test
    void gmailUsesGooglesServersAndTheAddressAsUsername() {
        MailServerSettings settings = MailboxConnectionService.settings(gmail("abcd efgh ijkl mnop"));

        assertThat(settings.imapHost()).isEqualTo("imap.gmail.com");
        assertThat(settings.imapPort()).isEqualTo(993);
        assertThat(settings.smtpHost()).isEqualTo("smtp.gmail.com");
        assertThat(settings.smtpSecurity()).isEqualTo(MailSecurity.TLS);
        assertThat(settings.username()).isEqualTo("info@acme.co.nz");
        // Google shows app passwords with spaces
        assertThat(settings.password()).isEqualTo("abcdefghijklmnop");
    }

    @Test
    void anotherHostNeedsBothServers() {
        ConnectMailboxRequest other = new ConnectMailboxRequest(
                MailboxPreset.OTHER,
                "info@acme.co.nz",
                Optional.of("acme-info"),
                "pw with space",
                Optional.of("Mail.Host.co.nz"),
                Optional.of(993),
                Optional.of(MailSecurity.TLS),
                Optional.of("mail.host.co.nz"),
                Optional.of(587),
                Optional.of(MailSecurity.STARTTLS));

        MailServerSettings settings = MailboxConnectionService.settings(other);

        assertThat(settings.imapHost()).isEqualTo("mail.host.co.nz");
        assertThat(settings.smtpPort()).isEqualTo(587);
        assertThat(settings.username()).isEqualTo("acme-info");
        assertThat(settings.password()).isEqualTo("pw with space");
    }

    @Test
    void anotherHostWithoutItsServersIsRefused() {
        ConnectMailboxRequest missing = new ConnectMailboxRequest(
                MailboxPreset.OTHER,
                "info@acme.co.nz",
                Optional.empty(),
                "pw",
                Optional.of("mail.host.co.nz"),
                Optional.of(993),
                Optional.of(MailSecurity.TLS),
                Optional.of("bad host name!"),
                Optional.of(587),
                Optional.of(MailSecurity.STARTTLS));

        assertThatThrownBy(() -> MailboxConnectionService.settings(missing)).isInstanceOf(CrmException.class);
    }
}
