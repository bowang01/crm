package nz.co.fernwork.crm.inbox.live;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.SignedOutEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class InboxEventHubTests {

    private static final UUID ACME = UUID.randomUUID();
    private static final UUID OTHER_BUSINESS = UUID.randomUUID();
    private static final UUID KIM = UUID.randomUUID();
    private static final UUID MERE = UUID.randomUUID();

    private final InboxEventHub hub = new InboxEventHub();

    @AfterEach
    void stop() {
        hub.stop();
    }

    @Test
    void aMemberKeepsAtMostFiveStreamsAndTheOldestCloses() {
        for (int i = 0; i < 7; i++) {
            hub.open(ACME, KIM, true);
        }
        hub.open(ACME, MERE, true);

        assertThat(hub.streams(ACME, KIM)).isEqualTo(InboxEventHub.MAX_PER_MEMBER);
        assertThat(hub.streams(ACME, MERE)).isEqualTo(1);
    }

    @Test
    void signingOutClosesTheUsersStreamsInEveryBusiness() {
        hub.open(ACME, KIM, true);
        hub.open(OTHER_BUSINESS, KIM, true);
        hub.open(ACME, MERE, true);

        hub.signedOut(new SignedOutEvent(KIM));

        assertThat(hub.streams(ACME, KIM)).isZero();
        assertThat(hub.streams(OTHER_BUSINESS, KIM)).isZero();
        assertThat(hub.streams(ACME, MERE)).isEqualTo(1);
    }

    @Test
    void membersWithoutTheInboxHearOnlyAboutTheirOwnConversations() {
        hub.open(ACME, KIM, true);
        hub.open(ACME, MERE, false);
        hub.open(OTHER_BUSINESS, MERE, true);

        assertThat(hub.receivers(ACME, Optional.empty())).isEqualTo(1);
        assertThat(hub.receivers(ACME, Optional.of(MERE))).isEqualTo(2);
        assertThat(hub.receivers(ACME, Optional.of(KIM))).isEqualTo(1);
    }

    @Test
    void anEventSaysOnlyWhatChanged() {
        UUID conversationId = UUID.randomUUID();

        assertThat(InboxEvent.message(conversationId).data())
                .containsOnlyKeys("type", "conversationId")
                .containsEntry("type", "MESSAGE")
                .containsEntry("conversationId", conversationId.toString());
        assertThat(InboxEvent.changed().data()).containsOnlyKeys("type").containsEntry("type", "CHANGED");
    }
}
