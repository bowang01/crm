package nz.co.fernwork.crm.messaging.message;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class MessageIdsTests {

    @Test
    void theDomainComesFromTheSendingAddress() {
        assertThat(MessageIds.domainOf("crm@Mail.Fernwork.co.nz")).isEqualTo("mail.fernwork.co.nz");
        assertThat(MessageIds.domainOf("")).isEqualTo("crm.invalid");
        assertThat(MessageIds.domainOf("no-at-sign")).isEqualTo("crm.invalid");
        assertThat(MessageIds.domainOf("x@bad domain>")).isEqualTo("crm.invalid");
    }

    @Test
    void aNewIdIsUniqueAndInAngleBrackets() {
        String first = MessageIds.newMessageId("mail.example");
        String second = MessageIds.newMessageId("mail.example");

        assertThat(first).startsWith("<").endsWith("@mail.example>").isNotEqualTo(second);
    }

    @Test
    void referencesKeepTheNewestTwentyOldestFirst() {
        List<String> thread =
                IntStream.rangeClosed(1, 25).mapToObj(i -> "<m" + i + "@x>").toList();

        assertThat(MessageIds.references(thread))
                .hasSize(MessageIds.MAX_REFERENCES)
                .startsWith("<m6@x>")
                .endsWith("<m25@x>");
        assertThat(MessageIds.references(List.of())).isEmpty();
    }
}
