package nz.co.fernwork.crm.inbox.message;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import nz.co.fernwork.crm.inbox.message.InboxMessage.Received;
import nz.co.fernwork.crm.messaging.spi.FetchedMail;
import org.junit.jupiter.api.Test;

class MailboxMailTests {

    private static final String MAILBOX = "info@acme.co.nz";
    private static final Instant NOW = Instant.parse("2026-12-29T09:00:00Z");

    private static FetchedMail mail(
            List<String> to, List<String> cc, Optional<String> messageId, Optional<Instant> date) {
        return new FetchedMail(
                7,
                false,
                Optional.of(MAILBOX),
                Optional.of("Acme"),
                Optional.empty(),
                to,
                cc,
                Optional.of("Quote"),
                "  Kia ora  ",
                List.of("plan.pdf"),
                messageId,
                date,
                "<p1@x>",
                "<p0@x> <p1@x>",
                false,
                false,
                false,
                Optional.empty(),
                Optional.empty(),
                List.of());
    }

    @Test
    void theOutsideRecipientIsTheFirstThatIsNeitherTheMailboxNorAColleague() {
        FetchedMail written = mail(
                List.of(MAILBOX, "bo@acme.co.nz"),
                List.of("kim@example.com", "ana@example.com"),
                Optional.empty(),
                Optional.empty());

        assertThat(MailboxMail.outsideRecipient(written, MAILBOX, Set.of("bo@acme.co.nz")))
                .contains("kim@example.com");
    }

    @Test
    void mailAmongColleaguesHasNoOutsideRecipient() {
        FetchedMail internal = mail(List.of("bo@acme.co.nz"), List.of(), Optional.empty(), Optional.empty());

        assertThat(MailboxMail.outsideRecipient(internal, MAILBOX, Set.of("bo@acme.co.nz")))
                .isEmpty();
    }

    @Test
    void theStoredMessageKeepsItsHeadersAndText() {
        Instant sent = NOW.minusSeconds(60);

        Received received = MailboxMail.received(
                mail(List.of(), List.of(), Optional.of("<m@x>"), Optional.of(sent)), MAILBOX, "<place@x>", NOW);

        assertThat(received.body()).isEqualTo("Kia ora");
        assertThat(received.internetMessageId()).isEqualTo("<m@x>");
        assertThat(received.receivedAt()).isEqualTo(sent);
        assertThat(received.inReplyTo()).contains("<p1@x>");
        assertThat(received.referenceIds()).containsExactly("<p0@x>", "<p1@x>");
        assertThat(received.attachmentNames()).containsExactly("plan.pdf");
    }

    @Test
    void mailWithoutMessageIdIsKnownByItsPlaceAndAFutureDateIsNotBelieved() {
        String place = MailboxMail.placeId("INBOX", 3, 7);

        Received received = MailboxMail.received(
                mail(List.of(), List.of(), Optional.empty(), Optional.of(NOW.plusSeconds(3600))), MAILBOX, place, NOW);

        assertThat(received.internetMessageId()).isEqualTo("<inbox.3.7@mailbox.invalid>");
        assertThat(received.receivedAt()).isEqualTo(NOW);
    }
}
