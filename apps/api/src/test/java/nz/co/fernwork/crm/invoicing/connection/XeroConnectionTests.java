package nz.co.fernwork.crm.invoicing.connection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class XeroConnectionTests {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    private static XeroConnection connected(String organisation) {
        return XeroConnection.connect(
                organisation, Optional.of("Demo"), "refresh", "access", NOW.plusSeconds(1800), UUID.randomUUID(), NOW);
    }

    @Test
    void aNewConnectionBooksToAccount200() {
        assertThat(connected("org-1").getSalesAccountCode()).isEqualTo("200");
    }

    @Test
    void reconnectingTheSameOrganisationKeepsTheAccountCode() {
        XeroConnection connection = connected("org-1");
        connection.changeSalesAccountCode("260");

        connection.reconnect("org-1", Optional.of("Demo"), "r2", "a2", NOW.plusSeconds(1800), NOW);

        assertThat(connection.getSalesAccountCode()).isEqualTo("260");
        assertThat(connection.getStatus()).isEqualTo(XeroConnectionStatus.ACTIVE);
    }

    @Test
    void newInvoicesGoToXeroUntilTheBusinessChoosesTheCrmAndReconnectingKeepsTheChoice() {
        XeroConnection connection = connected("org-1");
        assertThat(connection.isNewInvoicesInXero()).isTrue();

        connection.makeNewInvoicesInXero(false);
        connection.reconnect("org-1", Optional.of("Demo"), "r2", "a2", NOW.plusSeconds(1800), NOW);

        assertThat(connection.isNewInvoicesInXero()).isFalse();
    }

    @Test
    void connectingAnotherOrganisationStartsAgainWithTheDefaultAccount() {
        XeroConnection connection = connected("org-1");
        connection.changeSalesAccountCode("260");

        connection.reconnect("org-2", Optional.of("Other"), "r2", "a2", NOW.plusSeconds(1800), NOW);

        assertThat(connection.getSalesAccountCode()).isEqualTo("200");
        assertThat(connection.getXeroTenantId()).isEqualTo("org-2");
    }

    @Test
    void anAccessTokenCloseToExpiryIsNotUsed() {
        XeroConnection connection = connected("org-1");

        assertThat(connection.usableAccessToken(NOW, 120)).contains("access");
        assertThat(connection.usableAccessToken(NOW.plusSeconds(1750), 120)).isEmpty();
    }

    @Test
    void disconnectingClearsEveryToken() {
        XeroConnection connection = connected("org-1");

        connection.disconnect(NOW);

        assertThat(connection.getRefreshTokenEncrypted()).isEmpty();
        assertThat(connection.usableAccessToken(NOW, 0)).isEmpty();
    }
}
