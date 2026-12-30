package nz.co.fernwork.crm.messaging.mailbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.MailFolder;
import org.junit.jupiter.api.Test;

class MailboxConnectionTests {

    private static final Instant NOW = Instant.parse("2026-12-29T09:00:00Z");
    private static final UUID MEMBER = UUID.randomUUID();
    private static final MailServerSettings GMAIL = MailServerSettings.gmail("info@acme.co.nz", "secret");

    private static MailServerProbe probe(long inboxValidity, long inboxLast, long sentValidity, long sentLast) {
        return new MailServerProbe(
                new SyncPosition(inboxValidity, inboxLast),
                Optional.of("[Gmail]/Sent Mail"),
                Optional.of(new SyncPosition(sentValidity, sentLast)));
    }

    private static MailboxConnection connected() {
        return MailboxConnection.connect(
                MailboxPreset.GMAIL, "info@acme.co.nz", GMAIL, "enc", probe(1, 10, 2, 20), MEMBER, NOW);
    }

    @Test
    void connectingStartsActiveAtTheEndOfBothFolders() {
        MailboxConnection connection = connected();

        assertThat(connection.getStatus()).isEqualTo(MailboxStatus.ACTIVE);
        assertThat(connection.position(MailFolder.INBOX)).contains(new SyncPosition(1, 10));
        assertThat(connection.position(MailFolder.SENT)).contains(new SyncPosition(2, 20));
        assertThat(connection.getSentFolder()).contains("[Gmail]/Sent Mail");
    }

    @Test
    void withoutASentFolderOnlyTheInboxIsRead() {
        MailboxConnection connection = MailboxConnection.connect(
                MailboxPreset.OTHER,
                "info@acme.co.nz",
                GMAIL,
                "enc",
                new MailServerProbe(new SyncPosition(1, 10), Optional.empty(), Optional.empty()),
                MEMBER,
                NOW);

        assertThat(connection.position(MailFolder.SENT)).isEmpty();
    }

    @Test
    void aNewPasswordForTheSameMailboxKeepsWhereReadingStood() {
        MailboxConnection connection = connected();
        connection.setPosition(MailFolder.INBOX, new SyncPosition(1, 15));
        connection.markNeedsReconnect(MailServerException.AUTH_FAILED);

        connection.reconnect(MailboxPreset.GMAIL, "info@acme.co.nz", GMAIL, "enc2", probe(1, 30, 2, 40), MEMBER, NOW);

        assertThat(connection.getStatus()).isEqualTo(MailboxStatus.ACTIVE);
        assertThat(connection.getLastError()).isEmpty();
        assertThat(connection.position(MailFolder.INBOX)).contains(new SyncPosition(1, 15));
        assertThat(connection.position(MailFolder.SENT)).contains(new SyncPosition(2, 20));
    }

    @Test
    void anotherMailboxStartsAtItsOwnEnd() {
        MailboxConnection connection = connected();

        connection.reconnect(
                MailboxPreset.GMAIL,
                "sales@acme.co.nz",
                MailServerSettings.gmail("sales@acme.co.nz", "secret"),
                "enc2",
                probe(1, 30, 2, 40),
                MEMBER,
                NOW);

        assertThat(connection.position(MailFolder.INBOX)).contains(new SyncPosition(1, 30));
        assertThat(connection.position(MailFolder.SENT)).contains(new SyncPosition(2, 40));
    }

    @Test
    void aRenumberedInboxStartsAtItsNewEnd() {
        MailboxConnection connection = connected();

        connection.reconnect(MailboxPreset.GMAIL, "info@acme.co.nz", GMAIL, "enc2", probe(9, 3, 2, 40), MEMBER, NOW);

        assertThat(connection.position(MailFolder.INBOX)).contains(new SyncPosition(9, 3));
        assertThat(connection.position(MailFolder.SENT)).contains(new SyncPosition(2, 20));
    }

    @Test
    void disconnectingForgetsThePassword() {
        MailboxConnection connection = connected();

        connection.disconnect(NOW);

        assertThat(connection.getPasswordEncrypted()).isEmpty();
        assertThat(connection.getDeletedAt()).contains(NOW);
    }

    @Test
    void onlyHostsOtherThanGmailNeedACopyInTheSentFolder() {
        assertThat(MailboxPreset.GMAIL.needsSentCopy()).isFalse();
        assertThat(MailboxPreset.OTHER.needsSentCopy()).isTrue();
    }

    @Test
    void settingsNeverShowThePassword() {
        assertThat(GMAIL.toString()).doesNotContain("secret").contains("imap.gmail.com");
    }
}
