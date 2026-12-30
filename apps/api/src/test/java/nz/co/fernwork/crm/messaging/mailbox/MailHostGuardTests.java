package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;

class MailHostGuardTests {

    private final MailHostGuard guard = new MailHostGuard("greenmail");

    private static InetAddress ip(String literal) throws UnknownHostException {
        return InetAddress.getByName(literal);
    }

    @Test
    void refusesAddressesOfTheOwnNetwork() throws UnknownHostException {
        for (String literal : new String[] {
            "127.0.0.1",
            "10.0.0.5",
            "172.18.0.2",
            "192.168.1.1",
            "169.254.169.254",
            "100.64.0.1",
            "0.0.0.0",
            "224.0.0.1",
            "::1",
            "fe80::1",
            "fd00::1"
        }) {
            assertThat(MailHostGuard.publicAddress(ip(literal))).as(literal).isFalse();
        }
        assertThat(MailHostGuard.publicAddress(ip("142.250.4.108"))).isTrue();
        assertThat(MailHostGuard.publicAddress(ip("2607:f8b0:4023:c06::6c"))).isTrue();
    }

    @Test
    void wantsADottedNameNotAnAddress() {
        assertThat(MailHostGuard.publicName("imap.example.com")).isTrue();
        assertThat(MailHostGuard.publicName("db")).isFalse();
        assertThat(MailHostGuard.publicName("127.0.0.1")).isFalse();
        assertThat(MailHostGuard.publicName("::1")).isFalse();
    }

    @Test
    void refusesOtherPortsAndInternalNamesButNotTheTestServer() {
        MailServerSettings postgres = new MailServerSettings(
                "imap.example.com", 5432, MailSecurity.TLS, "smtp.example.com", 465, MailSecurity.TLS, "u", "p");
        MailServerSettings localhost = new MailServerSettings(
                "localhost", 993, MailSecurity.TLS, "smtp.example.com", 465, MailSecurity.TLS, "u", "p");
        MailServerSettings greenMail = new MailServerSettings(
                "greenmail", 3993, MailSecurity.TLS, "greenmail", 3465, MailSecurity.TLS, "u", "p");

        assertThatThrownBy(() -> guard.check(postgres))
                .isInstanceOfSatisfying(
                        MailServerException.class,
                        e -> assertThat(e.code()).isEqualTo(MailServerException.HOST_NOT_ALLOWED));
        assertThatThrownBy(() -> guard.check(localhost))
                .isInstanceOfSatisfying(
                        MailServerException.class,
                        e -> assertThat(e.code()).isEqualTo(MailServerException.HOST_NOT_ALLOWED));
        guard.check(greenMail);
    }

    @Test
    void theGuardedSocketRefusesAnInternalAddress() {
        assertThatThrownBy(() -> guard.socketFactory().createSocket("127.0.0.1", 993))
                .isInstanceOf(java.net.ConnectException.class);
    }
}
