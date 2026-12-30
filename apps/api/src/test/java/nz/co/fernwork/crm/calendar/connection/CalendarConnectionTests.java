package nz.co.fernwork.crm.calendar.connection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
import org.junit.jupiter.api.Test;

class CalendarConnectionTests {

    private static final Instant CONNECTED = Instant.parse("2026-12-30T01:00:00Z");

    private final CalendarConnection connection = CalendarConnection.connect(
            UUID.randomUUID(),
            CalendarProvider.GOOGLE,
            Optional.empty(),
            "r",
            "a",
            CONNECTED.plusSeconds(3600),
            CONNECTED);

    @Test
    void aSyncTokenReadAfterConnectingIsKept() {
        connection.storeSyncToken("token-1", CONNECTED.plusSeconds(60), CONNECTED.plusSeconds(90));

        assertThat(connection.getSyncToken()).contains("token-1");
    }

    @Test
    void aSyncTokenOfAnEarlierConnectionIsDropped() {
        connection.reconnect(Optional.empty(), "r2", "a2", CONNECTED.plusSeconds(7200), CONNECTED.plusSeconds(600));

        connection.storeSyncToken("old-token", CONNECTED.plusSeconds(60), CONNECTED.plusSeconds(700));

        assertThat(connection.getSyncToken()).isEmpty();
    }

    @Test
    void reconnectingAndDisconnectingForgetTheSyncToken() {
        connection.storeSyncToken("token-1", CONNECTED, CONNECTED);
        connection.reconnect(Optional.empty(), "r2", "a2", CONNECTED.plusSeconds(7200), CONNECTED.plusSeconds(600));
        assertThat(connection.getSyncToken()).isEmpty();

        connection.storeSyncToken("token-2", CONNECTED.plusSeconds(600), CONNECTED.plusSeconds(700));
        connection.disconnect(CONNECTED.plusSeconds(800));
        assertThat(connection.getSyncToken()).isEmpty();
    }
}
