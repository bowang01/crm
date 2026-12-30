package nz.co.fernwork.crm.calendar.provider;

import java.util.Optional;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/** Used when the app of a calendar provider is not configured outside development: connecting is refused (INTEGRATION_NOT_CONFIGURED). */
public class UnavailableCalendarClient implements CalendarClient {

    @Override
    public boolean available() {
        return false;
    }

    @Override
    public boolean local() {
        return false;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state, String codeChallenge) {
        throw notConfigured();
    }

    @Override
    public Tokens exchangeCode(String code, String redirectUri, String codeVerifier) {
        throw notConfigured();
    }

    @Override
    public Tokens refresh(String refreshToken) {
        throw notConfigured();
    }

    @Override
    public EventResult createEvent(String accessToken, CalendarEvent event) {
        throw notConfigured();
    }

    @Override
    public Optional<EventResult> updateEvent(
            String accessToken, String eventId, CalendarEvent event, boolean hadOnlineMeeting) {
        throw notConfigured();
    }

    @Override
    public void deleteEvent(String accessToken, String eventId) {
        throw notConfigured();
    }

    private static CrmException notConfigured() {
        return new CrmException(ErrorCode.INTEGRATION_NOT_CONFIGURED);
    }
}
