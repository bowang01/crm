package nz.co.fernwork.crm.calendar.sync;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.Outcome;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.PendingMeeting;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.Result;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService.Access;
import nz.co.fernwork.crm.calendar.provider.CalendarClient;
import nz.co.fernwork.crm.calendar.provider.CalendarClients;
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
import org.junit.jupiter.api.Test;

class MeetingEventWriterTests {

    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID OLD_OWNER = UUID.randomUUID();

    private final List<String> calls = new ArrayList<>();
    private final List<UUID> dropped = new ArrayList<>();
    private Access.Kind accessKind = Access.Kind.READY;
    private CalendarProvider ownerCalendar = CalendarProvider.MICROSOFT;
    private String meetingType = "TEAMS";
    private CalendarException failure;
    private boolean eventGone;

    private final CalendarClient client = new CalendarClient() {
        @Override
        public boolean local() {
            return true;
        }

        @Override
        public String authorizationUrl(String redirectUri, String state, String codeChallenge) {
            return "";
        }

        @Override
        public Tokens exchangeCode(String code, String redirectUri, String codeVerifier) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Tokens refresh(String refreshToken) {
            throw new UnsupportedOperationException();
        }

        @Override
        public EventResult createEvent(String accessToken, CalendarEvent event) {
            calls.add("create " + accessToken);
            fail();
            return new EventResult(
                    "new-event",
                    event.online() ? Optional.of("https://link/new") : Optional.empty(),
                    Optional.of("\"etag-1\""));
        }

        @Override
        public Optional<EventResult> updateEvent(
                String accessToken, String eventId, CalendarEvent event, boolean hadOnlineMeeting) {
            calls.add("update " + eventId + " " + accessToken);
            fail();
            return eventGone
                    ? Optional.empty()
                    : Optional.of(new EventResult(
                            eventId, event.online() ? Optional.of("https://link/same") : Optional.empty()));
        }

        @Override
        public void deleteEvent(String accessToken, String eventId) {
            calls.add("delete " + eventId + " " + accessToken);
            fail();
        }

        private void fail() {
            if (failure != null) {
                throw failure;
            }
        }
    };

    private final MeetingEventWriter writer = new MeetingEventWriter(
            new CalendarClients(client, client),
            new MeetingEventWriter.AccessSource(
                    userId -> new Access(
                            accessKind,
                            "token-of-" + (userId.equals(OWNER) ? "owner" : "old"),
                            accessKind == Access.Kind.READY ? Optional.of(ownerCalendar) : Optional.empty()),
                    dropped::add));

    @Test
    void aNewMeetingIsCreatedForItsOwnerWithATeamsLink() {
        Result result = writer.write(meeting(Optional.empty(), Optional.empty(), false, true, 0));

        assertThat(calls).containsExactly("create token-of-owner");
        assertThat(result.outcome()).isEqualTo(Outcome.SYNCED);
        assertThat(result.eventId()).contains("new-event");
        assertThat(result.calendarUserId()).contains(OWNER);
        assertThat(result.joinUrl()).contains("https://link/new");
        assertThat(result.calendarProvider()).contains("MICROSOFT");
    }

    @Test
    void aMeetMeetingGetsItsLinkFromGoogleAndATeamsMeetingDoesNot() {
        ownerCalendar = CalendarProvider.GOOGLE;
        meetingType = "MEET";

        Result meet = writer.write(meeting(Optional.empty(), Optional.empty(), false, true, 0));
        meetingType = "TEAMS";
        Result teams = writer.write(meeting(Optional.empty(), Optional.empty(), false, true, 0));

        assertThat(meet.joinUrl()).contains("https://link/new");
        assertThat(meet.calendarProvider()).contains("GOOGLE");
        assertThat(teams.joinUrl()).isEmpty();
        assertThat(MeetingEventWriter.online("MEET", CalendarProvider.MICROSOFT))
                .isFalse();
    }

    @Test
    void anEventInACalendarTheOwnerNoLongerUsesStaysAndANewOneIsMade() {
        ownerCalendar = CalendarProvider.GOOGLE;

        Result result = writer.write(meeting(Optional.of("event-1"), Optional.of(OWNER), false, false, 0));

        assertThat(calls).containsExactly("create token-of-owner");
        assertThat(result.calendarProvider()).contains("GOOGLE");
    }

    @Test
    void aMeetingThatIsNotOnlineKeepsNoLink() {
        Result result = writer.write(meeting(Optional.of("event-1"), Optional.of(OWNER), false, false, 0));

        assertThat(calls).containsExactly("update event-1 token-of-owner");
        assertThat(result.joinUrl()).isEmpty();
    }

    @Test
    void anEventThatIsGoneFromOutlookIsCreatedAgain() {
        eventGone = true;

        Result result = writer.write(meeting(Optional.of("event-1"), Optional.of(OWNER), false, false, 0));

        assertThat(calls).containsExactly("update event-1 token-of-owner", "create token-of-owner");
        assertThat(result.eventId()).contains("new-event");
    }

    @Test
    void theEtagOfTheWrittenEventIsKeptSoItsReadBackIsKnownAsTheCrmsOwn() {
        ownerCalendar = CalendarProvider.GOOGLE;

        Result result = writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 0));

        assertThat(result.etag()).contains("\"etag-1\"");
    }

    @Test
    void aHandedOverMeetingMovesToTheNewOwnersCalendar() {
        Result result = writer.write(meeting(Optional.of("event-1"), Optional.of(OLD_OWNER), false, false, 0));

        assertThat(calls).containsExactly("delete event-1 token-of-old", "create token-of-owner");
        assertThat(result.calendarUserId()).contains(OWNER);
        assertThat(result.eventId()).contains("new-event");
    }

    @Test
    void aDeletedMeetingIsRemovedFromTheCalendarThatHoldsIt() {
        Result result = writer.write(meeting(Optional.of("event-1"), Optional.of(OLD_OWNER), true, false, 0));

        assertThat(calls).containsExactly("delete event-1 token-of-old");
        assertThat(result.outcome()).isEqualTo(Outcome.NOT_IN_CALENDAR);
        assertThat(result.eventId()).isEmpty();
    }

    @Test
    void aDeletedMeetingThatWasNeverInOutlookNeedsNoCall() {
        Result result = writer.write(meeting(Optional.empty(), Optional.empty(), true, false, 0));

        assertThat(calls).isEmpty();
        assertThat(result.outcome()).isEqualTo(Outcome.NOT_IN_CALENDAR);
    }

    @Test
    void anOwnerWithoutAConnectionHasNothingInOutlook() {
        accessKind = Access.Kind.NOT_CONNECTED;

        Result result = writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 0));

        assertThat(calls).isEmpty();
        assertThat(result.outcome()).isEqualTo(Outcome.NOT_IN_CALENDAR);
    }

    @Test
    void aConnectionThatNeedsReconnectingFailsTheMeetingWithACode() {
        accessKind = Access.Kind.NEEDS_RECONNECT;

        Result result = writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 0));

        assertThat(calls).isEmpty();
        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.error()).contains(MeetingEventWriter.RECONNECT_NEEDED);
    }

    @Test
    void aRefusedTokenIsForgottenAndTriedAgainBeforeTheConnectionIsGivenUp() {
        failure = new CalendarException(CalendarException.AUTH, false);

        Result first = writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 0));
        Result last = writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 2));

        assertThat(dropped).containsExactly(OWNER, OWNER);
        assertThat(first.outcome()).isEqualTo(Outcome.RETRY);
        assertThat(last.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(last.error()).contains(MeetingEventWriter.RECONNECT_NEEDED);
    }

    @Test
    void anEventMadeForAPurgedMeetingIsRemovedAgain() {
        writer.discard(OWNER, "event-9");

        assertThat(calls).containsExactly("delete event-9 token-of-owner");
    }

    @Test
    void anEventThatCannotBeReachedIsLeftAndNeverThrows() {
        accessKind = Access.Kind.NEEDS_RECONNECT;

        writer.discard(OWNER, "event-9");

        assertThat(calls).isEmpty();
    }

    @Test
    void troubleThatMayPassIsTriedAgainThreeTimesThenFails() {
        failure = new CalendarException(CalendarException.UNAVAILABLE, true);

        assertThat(writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 0))
                        .outcome())
                .isEqualTo(Outcome.RETRY);
        assertThat(writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 1))
                        .outcome())
                .isEqualTo(Outcome.RETRY);
        Result last = writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 2));
        assertThat(last.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(last.error()).contains(CalendarException.UNAVAILABLE);
    }

    @Test
    void aRefusedRequestFailsAtOnce() {
        failure = new CalendarException(CalendarException.REJECTED, false);

        Result result = writer.write(meeting(Optional.empty(), Optional.empty(), false, false, 0));

        assertThat(result.outcome()).isEqualTo(Outcome.FAILED);
        assertThat(result.error()).contains(CalendarException.REJECTED);
    }

    @Test
    void theEventEndsWhenTheMeetingDoes() {
        PendingMeeting meeting = meeting(Optional.empty(), Optional.empty(), false, true, 0);

        CalendarClient.CalendarEvent event = MeetingEventWriter.toEvent(meeting, true);

        assertThat(event.end()).isEqualTo(Instant.parse("2026-12-22T02:30:00Z"));
        assertThat(event.transactionId()).isEqualTo(meeting.id().toString());
        assertThat(event.online()).isTrue();
    }

    private PendingMeeting meeting(
            Optional<String> eventId, Optional<UUID> eventUser, boolean deleted, boolean online, int attempts) {
        return new PendingMeeting(
                UUID.randomUUID(),
                OWNER,
                eventUser,
                eventId,
                eventId.isPresent() && online ? Optional.of("https://link/old") : Optional.empty(),
                eventId.isPresent() ? Optional.of("MICROSOFT") : Optional.empty(),
                deleted,
                online ? meetingType : "SITE",
                "Site visit",
                Instant.parse("2026-12-22T01:30:00Z"),
                60,
                Optional.empty(),
                List.of(),
                Optional.empty(),
                attempts);
    }
}
