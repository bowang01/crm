package nz.co.fernwork.crm.calendar.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.CalendarEvent;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

class GoogleCalendarClientTests {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final GoogleCalendarClient client = new GoogleCalendarClient(
            RestClient.create(), RestClient.create(), JSON, "https://accounts.example/auth", "id", "secret");

    @Test
    void anEventHasItsTimesInUtcItsPlaceNoteAndAttendees() {
        CalendarEvent event = new CalendarEvent(
                UUID.randomUUID().toString(),
                "Site visit",
                Instant.parse("2026-12-22T01:30:00.250Z"),
                Instant.parse("2026-12-22T02:30:00Z"),
                Optional.of("12 Queen St"),
                List.of("kim@example.com"),
                Optional.of("Bring samples"),
                true);

        Map<String, Object> body = GoogleCalendarClient.eventBody(event);

        assertThat(body)
                .containsEntry("summary", "Site visit")
                .containsEntry("location", "12 Queen St")
                .containsEntry("description", "Bring samples")
                .containsEntry("start", Map.of("dateTime", "2026-12-22T01:30:00Z"))
                .containsEntry("end", Map.of("dateTime", "2026-12-22T02:30:00Z"))
                .containsEntry("attendees", List.of(Map.of("email", "kim@example.com")));
    }

    @Test
    void theEventIdIsTheMeetingIdInCharactersGoogleAccepts() {
        String id = GoogleCalendarClient.eventId("0190A1B2-C3D4-7E5F-8A9B-0C1D2E3F4A5B");

        assertThat(id).isEqualTo("0190a1b2c3d47e5f8a9b0c1d2e3f4a5b").matches("[0-9a-v]{5,1024}");
    }

    @Test
    void aMeetLinkIsAskedForAndReadFromTheAnswer() {
        assertThat(GoogleCalendarClient.meetRequest("r-1"))
                .isEqualTo(Map.of(
                        "createRequest",
                        Map.of("requestId", "r-1", "conferenceSolutionKey", Map.of("type", "hangoutsMeet"))));
        assertThat(GoogleCalendarClient.joinUrl(JSON.readTree("{\"hangoutLink\":\"https://meet.google.com/abc\"}")))
                .contains("https://meet.google.com/abc");
        assertThat(GoogleCalendarClient.joinUrl(JSON.readTree("""
                        {"conferenceData":{"entryPoints":[
                          {"entryPointType":"phone","uri":"tel:+64"},
                          {"entryPointType":"video","uri":"https://meet.google.com/xyz"}]}}
                        """))).contains("https://meet.google.com/xyz");
        assertThat(GoogleCalendarClient.joinUrl(JSON.readTree("{\"id\":\"e\"}")))
                .isEmpty();
    }

    @Test
    void theAccountAddressComesFromTheIdToken() {
        String claims = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString("{\"email\":\"aroha@example.com\"}".getBytes(StandardCharsets.UTF_8));

        assertThat(client.emailOf("header." + claims + ".signature")).contains("aroha@example.com");
        assertThat(client.emailOf("not-a-token")).isEmpty();
        assertThat(client.emailOf("a.%%%.c")).isEmpty();
    }

    @Test
    void anEventReadBackHasItsTimesAttendeesAndEtag() {
        CalendarClient.RemoteEvent event = GoogleCalendarClient.parse(JSON.readTree("""
                {"id":"abc","etag":"\\"3\\"","status":"confirmed","summary":"Site visit",
                 "location":"12 Queen St","description":"Bring <b>samples</b>",
                 "start":{"dateTime":"2026-12-31T09:00:00+13:00"},"end":{"dateTime":"2026-12-31T10:30:00+13:00"},
                 "attendees":[{"email":"me@example.com","self":true},{"email":"kim@example.com"}],
                 "hangoutLink":"https://meet.google.com/abc","updated":"2026-12-29T03:00:00.123Z"}
                """));

        assertThat(event.id()).isEqualTo("abc");
        assertThat(event.etag()).contains("\"3\"");
        assertThat(event.cancelled()).isFalse();
        assertThat(event.start()).contains(Instant.parse("2026-12-30T20:00:00Z"));
        assertThat(event.end()).contains(Instant.parse("2026-12-30T21:30:00Z"));
        assertThat(event.attendees())
                .containsExactly(
                        new CalendarClient.Attendee("me@example.com", true),
                        new CalendarClient.Attendee("kim@example.com", false));
        assertThat(event.joinUrl()).contains("https://meet.google.com/abc");
        assertThat(event.updated()).contains(Instant.parse("2026-12-29T03:00:00.123Z"));
    }

    @Test
    void aCancelledOrAllDayEventIsReadAsSuch() {
        CalendarClient.RemoteEvent cancelled =
                GoogleCalendarClient.parse(JSON.readTree("{\"id\":\"abc\",\"status\":\"cancelled\"}"));
        CalendarClient.RemoteEvent allDay = GoogleCalendarClient.parse(JSON.readTree("""
                {"id":"def","start":{"date":"2026-12-31"},"end":{"date":"2027-01-01"}}
                """));

        assertThat(cancelled.cancelled()).isTrue();
        assertThat(allDay.start()).isEmpty();
        assertThat(allDay.end()).isEmpty();
    }

    @Test
    void consentAsksForOfflineAccessWithPkce() {
        String url = client.authorizationUrl("https://crm.example/cb", "state-1", "challenge-1");

        assertThat(url)
                .startsWith("https://accounts.example/auth?client_id=id")
                .contains("access_type=offline")
                .contains("code_challenge=challenge-1")
                .contains("code_challenge_method=S256")
                .contains("calendar.events");
    }

    @Test
    void aConnectionNeedsTheCalendarInTheGrantedScopes() {
        assertThat(
                        GoogleCalendarClient.grantsCalendar(
                                "openid https://www.googleapis.com/auth/calendar.events https://www.googleapis.com/auth/userinfo.email"))
                .isTrue();
        // An earlier grant of the whole calendar also lets the CRM write events
        assertThat(GoogleCalendarClient.grantsCalendar("openid https://www.googleapis.com/auth/calendar"))
                .isTrue();
    }

    @Test
    void aMemberWhoLeftTheCalendarOutAtConsentIsNotConnected() {
        assertThat(GoogleCalendarClient.grantsCalendar("openid https://www.googleapis.com/auth/userinfo.email"))
                .isFalse();
        assertThat(GoogleCalendarClient.grantsCalendar("")).isFalse();
        // Read-only access to the calendar cannot write the meetings
        assertThat(GoogleCalendarClient.grantsCalendar("openid https://www.googleapis.com/auth/calendar.readonly"))
                .isFalse();
    }
}
