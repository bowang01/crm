package nz.co.fernwork.crm.calendar.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.CalendarChange;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.Attendee;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.RemoteEvent;
import org.junit.jupiter.api.Test;

class RemoteChangesTests {

    private static final Instant NINE = Instant.parse("2026-12-30T20:00:00Z");
    private static final Instant UPDATED = Instant.parse("2026-12-29T03:00:00Z");

    @Test
    void aMovedEventGivesTheMeetingItsNewStartAndDuration() {
        CalendarChange change = RemoteChanges.toChange(event(Optional.of(NINE), Optional.of(NINE.plusSeconds(5400))));

        assertThat(change.cancelled()).isFalse();
        assertThat(change.startsAt()).contains(NINE);
        assertThat(change.durationMinutes()).contains(90);
        assertThat(change.title()).contains("Site visit");
        assertThat(change.etag()).contains("\"e-2\"");
        // When Google changed it, so a change older than the CRM's last write is not applied
        assertThat(change.updatedAt()).contains(UPDATED);
    }

    @Test
    void aNoteWithAngleBracketsThatIsNotHtmlComesBackAsTheCrmWroteIt() {
        assertThat(RemoteChanges.plainText("Meet at <Gate> 3, <Tom> brings keys"))
                .isEqualTo("Meet at <Gate> 3, <Tom> brings keys");
    }

    @Test
    void cuttingDoesNotSplitAnEmoji() {
        String text = "ab\uD83D\uDE00cd";

        assertThat(RemoteChanges.cut(text, 3)).isEqualTo("ab");
        assertThat(RemoteChanges.cut(text, 4)).isEqualTo("ab\uD83D\uDE00");
    }

    @Test
    void aDurationIsKeptBetweenFiveMinutesAndADay() {
        assertThat(RemoteChanges.toChange(event(Optional.of(NINE), Optional.of(NINE)))
                        .durationMinutes())
                .contains(5);
        assertThat(RemoteChanges.toChange(event(Optional.of(NINE), Optional.of(NINE.plusSeconds(3 * 86400))))
                        .durationMinutes())
                .contains(24 * 60);
    }

    @Test
    void anAllDayEventKeepsTheMeetingsTime() {
        CalendarChange change = RemoteChanges.toChange(event(Optional.empty(), Optional.empty()));

        assertThat(change.startsAt()).isEmpty();
        assertThat(change.durationMinutes()).isEmpty();
        assertThat(change.place()).contains("12 Queen St");
    }

    @Test
    void aCancelledEventCarriesNothingButItsId() {
        RemoteEvent cancelled = new RemoteEvent(
                "abc",
                Optional.empty(),
                true,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                List.of(),
                Optional.empty(),
                Optional.empty());

        CalendarChange change = RemoteChanges.toChange(cancelled);

        assertThat(change.cancelled()).isTrue();
        assertThat(change.eventId()).isEqualTo("abc");
    }

    @Test
    void aBlankTitleKeepsTheMeetingsAndABlankPlaceClearsIt() {
        RemoteEvent event = new RemoteEvent(
                "abc",
                Optional.empty(),
                false,
                Optional.of("  "),
                Optional.empty(),
                Optional.empty(),
                Optional.of(" "),
                Optional.empty(),
                List.of(),
                Optional.empty(),
                Optional.empty());

        CalendarChange change = RemoteChanges.toChange(event);

        assertThat(change.title()).isEmpty();
        assertThat(change.place()).isEmpty();
        assertThat(change.note()).isEmpty();
    }

    @Test
    void theMemberThemselvesAndRepeatedAddressesAreNotInvitedPeople() {
        List<String> emails = RemoteChanges.attendees(List.of(
                new Attendee("me@example.com", true),
                new Attendee("kim@example.com", false),
                new Attendee("KIM@example.com", false),
                new Attendee("lee@example.com", false)));

        assertThat(emails).containsExactly("kim@example.com", "lee@example.com");
    }

    @Test
    void atMostFiftyPeopleAreInvited() {
        List<Attendee> many = IntStream.range(0, 60)
                .mapToObj(i -> new Attendee("p" + i + "@example.com", false))
                .toList();

        assertThat(RemoteChanges.attendees(many)).hasSize(50);
    }

    @Test
    void htmlFromGooglesEditorBecomesTextWithItsLineBreaks() {
        assertThat(RemoteChanges.plainText("Bring <b>samples</b><br>Gate code 1234 &amp; ring"))
                .isEqualTo("Bring samples\nGate code 1234 & ring");
        assertThat(RemoteChanges.plainText("<ul><li>One</li><li>Two</li></ul>")).isEqualTo("One\nTwo");
    }

    @Test
    void plainTextStaysAsTheCrmWroteIt() {
        assertThat(RemoteChanges.plainText("Price < 500\n\nCall first")).isEqualTo("Price < 500\n\nCall first");
    }

    @Test
    void aLongTitleIsCut() {
        RemoteEvent event = new RemoteEvent(
                "abc",
                Optional.empty(),
                false,
                Optional.of("x".repeat(400)),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                List.of(),
                Optional.empty(),
                Optional.empty());

        assertThat(RemoteChanges.toChange(event).title())
                .hasValueSatisfying(title -> assertThat(title).hasSize(300));
    }

    private static RemoteEvent event(Optional<Instant> start, Optional<Instant> end) {
        return new RemoteEvent(
                "abc",
                Optional.of("\"e-2\""),
                false,
                Optional.of("Site visit"),
                start,
                end,
                Optional.of("12 Queen St"),
                Optional.of("Bring samples"),
                List.of(new Attendee("kim@example.com", false)),
                Optional.empty(),
                Optional.of(UPDATED));
    }
}
