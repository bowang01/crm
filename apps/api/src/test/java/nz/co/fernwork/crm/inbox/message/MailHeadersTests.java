package nz.co.fernwork.crm.inbox.message;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MailHeadersTests {

    @Test
    void inReplyToTakesTheFirstIdInBrackets() {
        assertThat(MailHeaders.inReplyTo("<a1@crm.example>")).contains("<a1@crm.example>");
        assertThat(MailHeaders.inReplyTo("  <a1@crm.example> <b2@x>")).contains("<a1@crm.example>");
        assertThat(MailHeaders.inReplyTo("no id here")).isEmpty();
        assertThat(MailHeaders.inReplyTo("")).isEmpty();
        assertThat(MailHeaders.inReplyTo(null)).isEmpty();
    }

    @Test
    void referencesAreReadOverFoldedLinesWithoutRepeats() {
        String folded = "<one@a>\r\n <two@b>\t<one@a> <three@c>";

        assertThat(MailHeaders.references(folded)).containsExactly("<one@a>", "<two@b>", "<three@c>");
    }

    @Test
    void onlyTheNewestTwentyReferencesAreKept() {
        String header = String.join(
                " ",
                IntStream.rangeClosed(1, 25).mapToObj(i -> "<id" + i + "@x>").toList());

        List<String> kept = MailHeaders.references(header);

        assertThat(kept)
                .hasSize(MailHeaders.MAX_REFERENCES)
                .startsWith("<id6@x>")
                .endsWith("<id25@x>");
    }

    @Test
    void idsWithSpacesOrTooLongAreNotIds() {
        assertThat(MailHeaders.references("<has space@x> <" + "a".repeat(299) + ">"))
                .isEmpty();
    }

    @Test
    void theParentIsTriedFirstThenTheNewestReference() {
        List<String> named =
                MailHeaders.named(Optional.of("<parent@x>"), List.of("<root@x>", "<middle@x>", "<parent@x>"));

        assertThat(named).containsExactly("<parent@x>", "<middle@x>", "<root@x>");
        assertThat(MailHeaders.named(Optional.empty(), List.of())).isEmpty();
    }
}
