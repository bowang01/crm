package nz.co.fernwork.crm.invoicing.connection;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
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

    @Test
    void aSyncThatSucceedsMovesTheCursorForwardOnlyAndClearsTheTrouble() {
        XeroConnection connection = connected("org-1");
        Instant later = NOW.plus(Duration.ofHours(1));
        connection.recordSyncFailure("UNAVAILABLE", NOW, Optional.empty());

        connection.recordSyncSuccess(later, true, true);
        connection.recordSyncSuccess(NOW, true, true);

        assertThat(connection.getSyncCursor()).contains(later);
        assertThat(connection.getLastSyncSucceededAt()).contains(later);
        assertThat(connection.getLastSyncErrorCode()).isEmpty();
        assertThat(connection.syncFailing()).isFalse();
    }

    @Test
    void aSyncThatDidNotSeeEveryChangeLeavesTheCursor() {
        XeroConnection connection = connected("org-1");
        connection.recordSyncSuccess(NOW, true, true);

        connection.recordSyncSuccess(NOW.plus(Duration.ofHours(1)), false, false);

        assertThat(connection.getSyncCursor()).contains(NOW);
    }

    @Test
    void theOpenInvoicesAreFollowedByIdWithoutACursorAndOnceADay() {
        XeroConnection connection = connected("org-1");
        assertThat(connection.fullSyncDue(NOW)).isTrue();

        connection.recordSyncSuccess(NOW, true, true);

        assertThat(connection.fullSyncDue(NOW.plus(Duration.ofHours(23)))).isFalse();
        assertThat(connection.fullSyncDue(NOW.plus(Duration.ofDays(1)))).isTrue();

        connection.requestFullSync();

        assertThat(connection.getSyncCursor()).isEmpty();
        assertThat(connection.fullSyncDue(NOW.plus(Duration.ofMinutes(1)))).isTrue();
    }

    @Test
    void aFailedSyncLeavesTheCursorAndPausesWhenXeroAsksToWait() {
        XeroConnection connection = connected("org-1");
        connection.recordSyncSuccess(NOW, true, true);
        Instant until = NOW.plus(Duration.ofMinutes(2));

        connection.recordSyncFailure("RATE_LIMITED", NOW.plusSeconds(10), Optional.of(until));

        assertThat(connection.getSyncCursor()).contains(NOW);
        assertThat(connection.getLastSyncErrorCode()).contains("RATE_LIMITED");
        assertThat(connection.syncPaused(NOW.plus(Duration.ofMinutes(1)))).isTrue();
        assertThat(connection.syncPaused(until)).isFalse();
    }

    @Test
    void theAdminsAreToldOnceWhenSyncsHaveFailedForThreeHours() {
        XeroConnection connection = connected("org-1");

        assertThat(connection.recordSyncFailure("UNAVAILABLE", NOW, Optional.empty()))
                .isFalse();
        assertThat(connection.recordSyncFailure("UNAVAILABLE", NOW.plus(Duration.ofMinutes(12)), Optional.empty()))
                .isFalse();
        assertThat(connection.recordSyncFailure("UNAVAILABLE", NOW.plus(Duration.ofHours(3)), Optional.empty()))
                .isTrue();
        assertThat(connection.recordSyncFailure("UNAVAILABLE", NOW.plus(Duration.ofHours(4)), Optional.empty()))
                .isFalse();
        assertThat(connection.syncFailing()).isTrue();
    }

    @Test
    void aSyncThatSucceedsInBetweenStartsTheThreeHoursAgainAndALaterProblemAlertsAgain() {
        XeroConnection connection = connected("org-1");
        connection.recordSyncFailure("UNAVAILABLE", NOW, Optional.empty());
        connection.recordSyncFailure("UNAVAILABLE", NOW.plus(Duration.ofHours(3)), Optional.empty());

        connection.recordSyncSuccess(NOW.plus(Duration.ofHours(4)), true, false);
        Instant again = NOW.plus(Duration.ofHours(5));

        assertThat(connection.recordSyncFailure("UNAVAILABLE", again, Optional.empty()))
                .isFalse();
        assertThat(connection.recordSyncFailure("UNAVAILABLE", again.plus(Duration.ofHours(3)), Optional.empty()))
                .isTrue();
    }

    @Test
    void aConnectionThatNeedsReconnectingAlertsAtOnce() {
        XeroConnection connection = connected("org-1");
        connection.markNeedsReconnect();

        assertThat(connection.recordSyncFailure("RECONNECT_NEEDED", NOW, Optional.empty()))
                .isTrue();
    }

    @Test
    void reconnectingStartsTheSyncAfreshByIdWithoutTrouble() {
        XeroConnection connection = connected("org-1");
        connection.recordSyncSuccess(NOW, true, true);
        connection.recordSyncFailure("AUTH", NOW.plus(Duration.ofHours(4)), Optional.empty());

        connection.reconnect("org-2", Optional.of("Other"), "r2", "a2", NOW.plusSeconds(1800), NOW);

        assertThat(connection.getSyncCursor()).isEmpty();
        assertThat(connection.fullSyncDue(NOW)).isTrue();
        assertThat(connection.getLastSyncErrorCode()).isEmpty();
        assertThat(connection.syncFailing()).isFalse();
    }

    @Test
    void anIncrementalSyncStillRunningDoesNotUndoAFullResync() {
        XeroConnection connection = connected("org-1");
        connection.recordSyncSuccess(NOW, true, true);
        Instant running = NOW.plus(Duration.ofHours(1));

        connection.requestFullSync();
        connection.recordSyncSuccess(running, true, false);

        assertThat(connection.getSyncCursor()).isEmpty();
        assertThat(connection.fullSyncDue(running)).isTrue();

        connection.recordSyncSuccess(running.plusSeconds(60), true, true);

        assertThat(connection.getSyncCursor()).contains(running.plusSeconds(60));
    }

    @Test
    void aSyncThatBeganBeforeTheConnectionWasMadeAgainMovesNothing() {
        XeroConnection connection = connected("org-1");
        Instant reconnected = NOW.plus(Duration.ofHours(2));
        connection.reconnect("org-1", Optional.of("Demo"), "r2", "a2", reconnected.plusSeconds(1800), reconnected);

        connection.recordSyncSuccess(reconnected.minusSeconds(30), true, true);

        assertThat(connection.getSyncCursor()).isEmpty();
        assertThat(connection.fullSyncDue(reconnected)).isTrue();
    }

    @Test
    void aLongPauseAskedByXeroIsToldOnceTheTroubleHasLastedThreeHours() {
        XeroConnection connection = connected("org-1");
        connection.recordSyncFailure("RATE_LIMITED", NOW, Optional.of(NOW.plus(Duration.ofHours(20))));

        assertThat(connection.alertDue(NOW.plus(Duration.ofHours(1)))).isFalse();
        assertThat(connection.alertDue(NOW.plus(Duration.ofHours(3)))).isTrue();
        assertThat(connection.alertDue(NOW.plus(Duration.ofHours(4)))).isFalse();
        assertThat(connection.syncFailing()).isTrue();
    }

    @Test
    void nothingIsToldWhileSyncingWorks() {
        assertThat(connected("org-1").alertDue(NOW.plus(Duration.ofDays(2)))).isFalse();
    }
}
