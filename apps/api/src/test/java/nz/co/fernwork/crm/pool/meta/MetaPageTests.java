package nz.co.fernwork.crm.pool.meta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;

class MetaPageTests {

    private static final Instant NOW = Instant.parse("2026-12-23T00:00:00Z");

    private static MetaPage page() {
        return MetaPage.connect("100", " My page ", "token", UUID.randomUUID(), NOW);
    }

    @Test
    void aPageTakesLeadsOnlyWithAWorkingTokenAndASource() {
        MetaPage page = page();
        assertThat(page.takesLeads()).isFalse();

        page.link(Optional.empty(), Optional.of(UUID.randomUUID()));
        assertThat(page.takesLeads()).isTrue();

        page.markNeedsReconnect();
        assertThat(page.takesLeads()).isFalse();
    }

    @Test
    void eachPlatformsLeadsGoToItsOwnSource() {
        MetaPage page = page();
        UUID facebook = UUID.randomUUID();
        UUID instagram = UUID.randomUUID();

        page.link(Optional.of(facebook), Optional.of(instagram));
        assertThat(page.sourceFor(false)).contains(facebook);
        assertThat(page.sourceFor(true)).contains(instagram);

        page.link(Optional.of(facebook), Optional.empty());
        assertThat(page.sourceFor(true)).isEmpty();
    }

    @Test
    void aPageThatNeedsANewConnectionCannotGetASourceButCanLoseIt() {
        MetaPage page = page();
        page.markNeedsReconnect();

        assertThatThrownBy(() -> page.link(Optional.empty(), Optional.of(UUID.randomUUID())))
                .isInstanceOf(CrmException.class);
        page.link(Optional.empty(), Optional.empty());
        assertThat(page.getSourceId()).isEmpty();
    }

    @Test
    void connectingAgainKeepsTheSourceAndMakesTheTokenWorkAgain() {
        MetaPage page = page();
        UUID source = UUID.randomUUID();
        page.link(Optional.of(source), Optional.empty());
        page.markNeedsReconnect();

        page.reconnect("Renamed", "new-token", UUID.randomUUID(), NOW);

        assertThat(page.getPageName()).isEqualTo("Renamed");
        assertThat(page.getSourceId()).contains(source);
        assertThat(page.takesLeads()).isTrue();
    }

    @Test
    void disconnectingClearsTheTokenAndTheSource() {
        MetaPage page = page();
        page.link(Optional.of(UUID.randomUUID()), Optional.of(UUID.randomUUID()));

        page.disconnect(NOW);

        assertThat(page.getPageTokenEncrypted()).isEmpty();
        assertThat(page.getSourceId()).isEmpty();
        assertThat(page.getInstagramSourceId()).isEmpty();
        assertThat(page.getDeletedAt()).contains(NOW);
        assertThat(page.getPageName()).isEqualTo("My page");
    }
}
