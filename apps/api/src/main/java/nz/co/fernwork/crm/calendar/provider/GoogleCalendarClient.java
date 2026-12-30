package nz.co.fernwork.crm.calendar.provider;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Google Calendar through Google's OAuth 2.0 for web servers (authorisation code with PKCE, offline access) and the
 * Calendar API v3 (docs/adr/0018). Events go to the primary calendar; Google sends the invitations. A Google Meet
 * link is asked for with a conference create request. Answer bodies are never read for errors or logged: they can
 * echo titles and addresses.
 */
public class GoogleCalendarClient implements CalendarClient {

    static final String SCOPES = "openid email https://www.googleapis.com/auth/calendar.events";

    private final RestClient tokenClient;
    private final RestClient calendarClient;
    private final JsonMapper jsonMapper;
    private final String authorizeUrl;
    private final String clientId;
    private final String clientSecret;

    public GoogleCalendarClient(
            RestClient tokenClient,
            RestClient calendarClient,
            JsonMapper jsonMapper,
            String authorizeUrl,
            String clientId,
            String clientSecret) {
        this.tokenClient = tokenClient;
        this.calendarClient = calendarClient;
        this.jsonMapper = jsonMapper;
        this.authorizeUrl = authorizeUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    @Override
    public boolean local() {
        return false;
    }

    @Override
    public String authorizationUrl(String redirectUri, String state, String codeChallenge) {
        // offline and consent: Google sends a refresh token only then
        return authorizeUrl
                + "?client_id=" + encode(clientId)
                + "&response_type=code"
                + "&redirect_uri=" + encode(redirectUri)
                + "&scope=" + encode(SCOPES)
                + "&state=" + encode(state)
                + "&code_challenge=" + encode(codeChallenge)
                + "&code_challenge_method=S256"
                + "&access_type=offline"
                + "&prompt=consent%20select_account"
                + "&include_granted_scopes=true";
    }

    @Override
    public Tokens exchangeCode(String code, String redirectUri, String codeVerifier) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("code_verifier", codeVerifier);
        JsonNode answer = token(form);
        return new Tokens(
                refreshTokenOf(answer),
                answer.get("access_token").asString(),
                answer.path("expires_in").asLong(3600),
                emailOf(answer.path("id_token").asString("")));
    }

    @Override
    public Tokens refresh(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        JsonNode answer = token(form);
        return new Tokens(
                refreshTokenOf(answer),
                answer.get("access_token").asString(),
                answer.path("expires_in").asLong(3600),
                Optional.empty());
    }

    @Override
    public EventResult createEvent(String accessToken, CalendarEvent event) {
        String id = eventId(event.transactionId());
        Map<String, Object> body = eventBody(event);
        if (event.online()) {
            body.put("conferenceData", meetRequest(id));
        }
        Map<String, Object> created = new HashMap<>(body);
        // A chosen id makes a retried create harmless: Google answers 409 when the id is taken
        created.put("id", id);
        try {
            return result(call(() -> calendarClient
                    .post()
                    .uri("/calendars/primary/events?conferenceDataVersion=1&sendUpdates=all")
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(created)
                    .retrieve()
                    .body(JsonNode.class)));
        } catch (ConflictException e) {
            // The id is taken: by the first try of this create, or by an event of an earlier connection, which may
            // have old details or be cancelled (Google keeps the ids of deleted events). It gets this meeting's
            // details and is confirmed again, so the attendees are invited to what the CRM holds now.
            body.put("status", "confirmed");
            try {
                return result(call(() -> calendarClient
                        .patch()
                        .uri("/calendars/primary/events/{id}?conferenceDataVersion=1&sendUpdates=all", id)
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(JsonNode.class)));
            } catch (ConflictException | GoneException again) {
                throw new CalendarException(CalendarException.REJECTED, false);
            }
        } catch (GoneException e) {
            throw new CalendarException(CalendarException.REJECTED, false);
        }
    }

    @Override
    public Optional<EventResult> updateEvent(
            String accessToken, String eventId, CalendarEvent event, boolean hadOnlineMeeting) {
        Map<String, Object> body = eventBody(event);
        if (event.online() && !hadOnlineMeeting) {
            body.put("conferenceData", meetRequest(UUID.randomUUID().toString()));
        } else if (!event.online() && hadOnlineMeeting) {
            body.put("conferenceData", null);
        }
        try {
            return Optional.of(result(call(() -> calendarClient
                    .patch()
                    .uri("/calendars/primary/events/{id}?conferenceDataVersion=1&sendUpdates=all", eventId)
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class))));
        } catch (GoneException e) {
            return Optional.empty();
        } catch (ConflictException e) {
            throw new CalendarException(CalendarException.REJECTED, false);
        }
    }

    @Override
    public void deleteEvent(String accessToken, String eventId) {
        try {
            call(() -> calendarClient
                    .delete()
                    .uri("/calendars/primary/events/{id}?sendUpdates=all", eventId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .toBodilessEntity());
        } catch (GoneException e) {
            // Already gone from the calendar: that is what was wanted
        } catch (ConflictException e) {
            throw new CalendarException(CalendarException.REJECTED, false);
        }
    }

    /** The JSON of an event without the parts that only a create sends. Package-private for the unit test. */
    static Map<String, Object> eventBody(CalendarEvent event) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("summary", event.title());
        body.put("description", event.note().orElse(""));
        body.put("location", event.place().orElse(""));
        body.put("start", Map.of("dateTime", rfc3339(event.start())));
        body.put("end", Map.of("dateTime", rfc3339(event.end())));
        List<Map<String, Object>> attendees = new ArrayList<>();
        for (String address : event.attendees()) {
            attendees.add(Map.of("email", address));
        }
        body.put("attendees", attendees);
        return body;
    }

    /**
     * The event id Google gets: the meeting id without its dashes. Hex digits are base32hex characters, and 32 of
     * them are within Google's 5 to 1024. Package-private for the unit test.
     */
    static String eventId(String transactionId) {
        return transactionId.replace("-", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** Asks Google for a Meet link. Package-private for the unit test. */
    static Map<String, Object> meetRequest(String requestId) {
        return Map.of(
                "createRequest",
                Map.of("requestId", requestId, "conferenceSolutionKey", Map.of("type", "hangoutsMeet")));
    }

    /** The Meet link of an event: hangoutLink, else the video entry point. Package-private for the unit test. */
    static Optional<String> joinUrl(JsonNode answer) {
        if (answer.path("hangoutLink").isString()) {
            return Optional.of(answer.get("hangoutLink").asString());
        }
        for (JsonNode entry : answer.path("conferenceData").path("entryPoints")) {
            if ("video".equals(entry.path("entryPointType").asString(""))
                    && entry.path("uri").isString()) {
                return Optional.of(entry.get("uri").asString());
            }
        }
        return Optional.empty();
    }

    private static EventResult result(JsonNode answer) {
        if (answer == null || !answer.hasNonNull("id")) {
            throw new CalendarException(CalendarException.UNAVAILABLE, true);
        }
        return new EventResult(answer.get("id").asString(), joinUrl(answer));
    }

    private static String rfc3339(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC).withNano(0).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private static Optional<String> refreshTokenOf(JsonNode answer) {
        return answer.hasNonNull("refresh_token")
                ? Optional.of(answer.get("refresh_token").asString())
                : Optional.empty();
    }

    /**
     * The account's address from the ID token. It came straight from Google's token endpoint over TLS, so its
     * signature need not be checked (OpenID Connect Core 3.1.3.7). Package-private for the unit test.
     */
    Optional<String> emailOf(String idToken) {
        String[] parts = idToken.split("\\.");
        if (parts.length < 2) {
            return Optional.empty();
        }
        try {
            JsonNode claims = jsonMapper.readTree(Base64.getUrlDecoder().decode(parts[1]));
            return claims.path("email").isString()
                    ? Optional.of(claims.get("email").asString()).filter(text -> !text.isBlank())
                    : Optional.empty();
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    private JsonNode token(MultiValueMap<String, String> form) {
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        try {
            JsonNode answer = tokenClient
                    .post()
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
            if (answer == null || !answer.hasNonNull("access_token")) {
                throw new CalendarException(CalendarException.UNAVAILABLE, true);
            }
            return answer;
        } catch (RestClientResponseException e) {
            // 400 invalid_grant (a bad code, a revoked or expired refresh token) and 401: consent again
            throw failure(e.getStatusCode(), true);
        } catch (RestClientException e) {
            throw new CalendarException(CalendarException.UNAVAILABLE, true);
        }
    }

    private static <T> T call(Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException e) {
            int code = e.getStatusCode().value();
            if (code == 404 || code == 410) {
                throw new GoneException();
            }
            if (code == 409) {
                throw new ConflictException();
            }
            throw failure(e.getStatusCode(), false);
        } catch (RestClientException e) {
            throw new CalendarException(CalendarException.UNAVAILABLE, true);
        }
    }

    private static CalendarException failure(HttpStatusCode status, boolean tokenEndpoint) {
        int code = status.value();
        if (code == 401 || (tokenEndpoint && (code == 400 || code == 403))) {
            return new CalendarException(CalendarException.AUTH, false);
        }
        if (code == 429 || code >= 500 || code == 408) {
            return new CalendarException(CalendarException.UNAVAILABLE, true);
        }
        // 403 on the API is a quota (rate limit) or a refused request; quotas pass
        return new CalendarException(CalendarException.REJECTED, code == 403);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    /** The event does not exist (404 or 410). Never leaves this class. */
    private static final class GoneException extends RuntimeException {
        GoneException() {
            super(null, null, false, false);
        }
    }

    /** The event id is taken (409). Never leaves this class. */
    private static final class ConflictException extends RuntimeException {
        ConflictException() {
            super(null, null, false, false);
        }
    }
}
