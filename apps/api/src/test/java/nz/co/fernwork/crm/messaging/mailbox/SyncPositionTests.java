package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SyncPositionTests {

    @Test
    void aNewFolderStartsAtItsEndSoNoHistoryIsRead() {
        assertThat(SyncPosition.startAt(7, 101)).isEqualTo(new SyncPosition(7, 100));
        assertThat(SyncPosition.startAt(7, 1)).isEqualTo(new SyncPosition(7, 0));
    }

    @Test
    void theSameUidValidityReadsOnFromTheLastUid() {
        SyncPosition.Plan plan = new SyncPosition(7, 100).plan(7, 120);

        assertThat(plan.read()).isTrue();
        assertThat(plan.position()).isEqualTo(new SyncPosition(7, 100));
    }

    @Test
    void aRenumberedFolderSkipsToItsNewEndAndReadsNothing() {
        SyncPosition.Plan plan = new SyncPosition(7, 100).plan(8, 31);

        assertThat(plan.read()).isFalse();
        assertThat(plan.position()).isEqualTo(new SyncPosition(8, 30));
    }

    @Test
    void thePositionNeverMovesBack() {
        SyncPosition position = new SyncPosition(7, 100);

        assertThat(position.readUpTo(105)).isEqualTo(new SyncPosition(7, 105));
        assertThat(position.readUpTo(90)).isEqualTo(position);
    }
}
