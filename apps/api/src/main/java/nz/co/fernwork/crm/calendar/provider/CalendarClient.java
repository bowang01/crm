package nz.co.fernwork.crm.calendar.provider;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The only code that talks to a calendar service (docs/adr/0009). Plain HTTPS, no SDK. Every method either
 * works or throws {@link CalendarException}; none logs a title, an address or a token.
 */
public interface CalendarClient {

    /** False when connecting cannot work on this server (no app configured). */
    default boolean available() {
        return true;
    }

    /** True for the stand-in used in development when the provider's app is not configured: it only pretends. */
    boolean local();

    /** The address the member is sent to, to give their consent. */
    String authorizationUrl(String redirectUri, String state, String codeChallenge);

    /** Swaps the code the service sent back for tokens, and finds out whose account it is. */
    Tokens exchangeCode(String code, String redirectUri, String codeVerifier);

    /** New tokens for a refresh token; the answer may hold a new refresh token. */
    Tokens refresh(String refreshToken);

    /** Writes an event to the member's main calendar. */
    EventResult createEvent(String accessToken, CalendarEvent event);

    /** Changes an event; empty when the event no longer exists in the calendar. */
    Optional<EventResult> updateEvent(
            String accessToken, String eventId, CalendarEvent event, boolean hadOnlineMeeting);

    /** Removes an event; an event that is already gone is a success. */
    void deleteEvent(String accessToken, String eventId);

    /** Tokens of one member. The refresh token is empty when the service did not send a new one. */
    record Tokens(
            Optional<String> refreshToken, String accessToken, long expiresInSeconds, Optional<String> accountEmail) {}

    /** What is written to the calendar. {@code transactionId} makes a retried create harmless. */
    record CalendarEvent(
            String transactionId,
            String title,
            Instant start,
            Instant end,
            Optional<String> place,
            List<String> attendees,
            Optional<String> note,
            boolean online) {}

    /** The event the service made or changed, with its Teams link when it has one. */
    record EventResult(String eventId, Optional<String> joinUrl) {}
}
