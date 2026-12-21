package nz.co.fernwork.crm.calendar.provider;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.CalendarEvent;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

class MicrosoftCalendarClientTests {

    @Test
    void anEventIsSentInUtcWithItsAttendeesAndPlace() {
        CalendarEvent event = new CalendarEvent(
                "tx-1",
                "Site visit",
                Instant.parse("2026-12-22T01:30:00Z"),
                Instant.parse("2026-12-22T02:30:00Z"),
                Optional.of("12 Example Road"),
                List.of("a@example.com"),
                Optional.of("Bring the plans"),
                false);

        Map<String, Object> body = MicrosoftCalendarClient.eventBody(event);

        assertThat(body.get("subject")).isEqualTo("Site visit");
        assertThat(body.get("start")).isEqualTo(Map.of("dateTime", "2026-12-22T01:30:00", "timeZone", "UTC"));
        assertThat(body.get("end")).isEqualTo(Map.of("dateTime", "2026-12-22T02:30:00", "timeZone", "UTC"));
        assertThat(body.get("location")).isEqualTo(Map.of("displayName", "12 Example Road"));
        assertThat(body.get("attendees"))
                .isEqualTo(List.of(Map.of("emailAddress", Map.of("address", "a@example.com"), "type", "required")));
        assertThat(body).doesNotContainKeys("isOnlineMeeting", "transactionId");
    }

    @Test
    void theAuthorizationAddressAsksForPkceAndTheCalendarScope() {
        MicrosoftCalendarClient client = new MicrosoftCalendarClient(
                RestClient.create(), RestClient.create(), "https://login.example/authorize", "client 1", "secret");

        String url = client.authorizationUrl("https://crm.example/cb", "state1", "challenge1");

        assertThat(url)
                .startsWith("https://login.example/authorize?client_id=client+1&response_type=code")
                .contains("redirect_uri=https%3A%2F%2Fcrm.example%2Fcb")
                .contains("code_challenge=challenge1&code_challenge_method=S256")
                .contains("scope=offline_access+Calendars.ReadWrite+User.Read")
                .contains("state=state1")
                .doesNotContain("secret");
    }
}
