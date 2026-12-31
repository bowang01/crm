package nz.co.fernwork.crm.calendar.provider;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Used when no Microsoft app is configured (a development machine, the tests). It writes nothing anywhere: it
 * invents event ids and a Teams link and logs only ids, so the whole flow can be tried without an account.
 */
public class LocalCalendarClient implements CalendarClient {

    private static final Logger LOG = LoggerFactory.getLogger(LocalCalendarClient.class);

    /** Where its pretend online meeting links point: Teams for Outlook, Meet for Google. */
    private final String linkPrefix;

    public LocalCalendarClient(CalendarProvider provider) {
        this.linkPrefix = provider == CalendarProvider.GOOGLE ? "https://meet.invalid/" : "https://teams.invalid/l/";
    }

    /** The "code" the local consent step sends back. */
    public static final String LOCAL_CODE = "local";

    @Override
    public boolean local() {
        return true;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state, String codeChallenge) {
        return redirectUri + "?code=" + LOCAL_CODE + "&state=" + state;
    }

    @Override
    public Tokens exchangeCode(String code, String redirectUri, String codeVerifier) {
        if (!LOCAL_CODE.equals(code)) {
            throw new CalendarException(CalendarException.AUTH, false);
        }
        return new Tokens(Optional.of("local-refresh"), "local-access", 3600, Optional.of("member@example.invalid"));
    }

    @Override
    public Tokens refresh(String refreshToken) {
        return new Tokens(Optional.empty(), "local-access", 3600, Optional.empty());
    }

    @Override
    public EventResult createEvent(String accessToken, CalendarEvent event) {
        String id = "local-" + UUID.randomUUID();
        LOG.info("Local calendar: event {} created", id);
        return new EventResult(id, event.online() ? Optional.of(linkPrefix + id) : Optional.empty());
    }

    @Override
    public Optional<EventResult> updateEvent(
            String accessToken, String eventId, CalendarEvent event, boolean hadOnlineMeeting) {
        LOG.info("Local calendar: event {} changed", eventId);
        Optional<String> joinUrl = event.online() ? Optional.of(linkPrefix + eventId) : Optional.empty();
        return Optional.of(new EventResult(eventId, joinUrl));
    }

    @Override
    public void deleteEvent(String accessToken, String eventId) {
        LOG.info("Local calendar: event {} deleted", eventId);
    }

    /** Nothing changes in a calendar that does not exist. */
    @Override
    public ChangesPage listChanges(
            String accessToken, Optional<String> syncToken, Optional<String> pageToken, Instant timeMin) {
        return new ChangesPage(List.of(), Optional.empty(), Optional.of("local"));
    }
}
