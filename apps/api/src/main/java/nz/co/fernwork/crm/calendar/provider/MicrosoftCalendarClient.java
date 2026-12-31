package nz.co.fernwork.crm.calendar.provider;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;

/**
 * Microsoft 365 through the Microsoft identity platform (OAuth 2.0 authorisation code flow with PKCE, the
 * common endpoint) and Microsoft Graph (docs/adr/0009). Answer bodies are never read for errors or logged:
 * they can echo titles and addresses.
 */
public class MicrosoftCalendarClient implements CalendarClient {

    static final String SCOPES = "offline_access Calendars.ReadWrite User.Read";

    private final RestClient loginClient;
    private final RestClient graphClient;
    private final String clientId;
    private final String clientSecret;
    private final String authorizeUrl;

    public MicrosoftCalendarClient(
            RestClient loginClient, RestClient graphClient, String authorizeUrl, String clientId, String clientSecret) {
        this.loginClient = loginClient;
        this.graphClient = graphClient;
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
        return authorizeUrl
                + "?client_id=" + encode(clientId)
                + "&response_type=code"
                + "&redirect_uri=" + encode(redirectUri)
                + "&response_mode=query"
                + "&scope=" + encode(SCOPES)
                + "&state=" + encode(state)
                + "&code_challenge=" + encode(codeChallenge)
                + "&code_challenge_method=S256"
                + "&prompt=select_account";
    }

    @Override
    public Tokens exchangeCode(String code, String redirectUri, String codeVerifier) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", redirectUri);
        form.add("code_verifier", codeVerifier);
        form.add("scope", SCOPES);
        Tokens tokens = token(form);
        return new Tokens(
                tokens.refreshToken(),
                tokens.accessToken(),
                tokens.expiresInSeconds(),
                accountEmail(tokens.accessToken()));
    }

    @Override
    public Tokens refresh(String refreshToken) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "refresh_token");
        form.add("refresh_token", refreshToken);
        form.add("scope", SCOPES);
        return token(form);
    }

    @Override
    public EventResult createEvent(String accessToken, CalendarEvent event) {
        Map<String, Object> body = eventBody(event);
        body.put("transactionId", event.transactionId());
        if (event.online()) {
            body.put("isOnlineMeeting", true);
            body.put("onlineMeetingProvider", "teamsForBusiness");
        }
        try {
            JsonNode answer = graph(() -> graphClient
                    .post()
                    .uri("/me/events")
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class));
            return result(answer);
        } catch (GoneException e) {
            throw new CalendarException(CalendarException.REJECTED, false);
        }
    }

    @Override
    public Optional<EventResult> updateEvent(
            String accessToken, String eventId, CalendarEvent event, boolean hadOnlineMeeting) {
        Map<String, Object> body = eventBody(event);
        if (event.online() && !hadOnlineMeeting) {
            body.put("isOnlineMeeting", true);
            body.put("onlineMeetingProvider", "teamsForBusiness");
        } else if (!event.online() && hadOnlineMeeting) {
            body.put("isOnlineMeeting", false);
        }
        try {
            JsonNode answer = graph(() -> graphClient
                    .patch()
                    .uri("/me/events/{id}", eventId)
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class));
            return Optional.of(result(answer));
        } catch (GoneException e) {
            return Optional.empty();
        }
    }

    @Override
    public void deleteEvent(String accessToken, String eventId) {
        try {
            graph(() -> graphClient
                    .delete()
                    .uri("/me/events/{id}", eventId)
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .toBodilessEntity());
        } catch (GoneException e) {
            // Already gone from the calendar: that is what was wanted
        }
    }

    /** The JSON of an event without the parts that only a create sends. Package-private for the unit test. */
    static Map<String, Object> eventBody(CalendarEvent event) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("subject", event.title());
        Map<String, Object> text = new LinkedHashMap<>();
        text.put("contentType", "text");
        text.put("content", event.note().orElse(""));
        body.put("body", text);
        body.put("start", dateTime(event.start()));
        body.put("end", dateTime(event.end()));
        body.put("location", Map.of("displayName", event.place().orElse("")));
        List<Map<String, Object>> attendees = new ArrayList<>();
        for (String address : event.attendees()) {
            attendees.add(Map.of("emailAddress", Map.of("address", address), "type", "required"));
        }
        body.put("attendees", attendees);
        return body;
    }

    private static Map<String, String> dateTime(java.time.Instant instant) {
        return Map.of(
                "dateTime",
                instant.atOffset(ZoneOffset.UTC)
                        .toLocalDateTime()
                        .withNano(0)
                        .format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
                "timeZone",
                "UTC");
    }

    private static EventResult result(JsonNode answer) {
        if (answer == null || !answer.hasNonNull("id")) {
            throw new CalendarException(CalendarException.UNAVAILABLE, true);
        }
        Optional<String> joinUrl = Optional.ofNullable(
                        answer.path("onlineMeeting").path("joinUrl"))
                .filter(JsonNode::isString)
                .map(JsonNode::asString);
        return new EventResult(answer.get("id").asString(), joinUrl);
    }

    private Tokens token(MultiValueMap<String, String> form) {
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        try {
            JsonNode answer = loginClient
                    .post()
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
            if (answer == null || !answer.hasNonNull("access_token")) {
                throw new CalendarException(CalendarException.UNAVAILABLE, true);
            }
            return new Tokens(
                    answer.hasNonNull("refresh_token")
                            ? Optional.of(answer.get("refresh_token").asString())
                            : Optional.empty(),
                    answer.get("access_token").asString(),
                    answer.path("expires_in").asLong(3600),
                    Optional.empty());
        } catch (RestClientResponseException e) {
            // 400 (invalid_grant, bad code) and 401: the member has to consent again
            throw failure(e.getStatusCode(), true);
        } catch (RestClientException e) {
            throw new CalendarException(CalendarException.UNAVAILABLE, true);
        }
    }

    private Optional<String> accountEmail(String accessToken) {
        JsonNode me;
        try {
            me = graph(() -> graphClient
                    .get()
                    .uri("/me?$select=mail,userPrincipalName")
                    .header("Authorization", "Bearer " + accessToken)
                    .retrieve()
                    .body(JsonNode.class));
        } catch (GoneException e) {
            return Optional.empty();
        }
        if (me == null) {
            return Optional.empty();
        }
        String mail = me.path("mail").isString() ? me.get("mail").asString() : "";
        String principal = me.path("userPrincipalName").isString()
                ? me.get("userPrincipalName").asString()
                : "";
        return Optional.of(mail.isBlank() ? principal : mail).filter(text -> !text.isBlank());
    }

    private <T> T graph(java.util.function.Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404 || e.getStatusCode().value() == 410) {
                throw new GoneException();
            }
            throw failure(e.getStatusCode(), false);
        } catch (RestClientException e) {
            throw new CalendarException(CalendarException.UNAVAILABLE, true);
        }
    }

    private static CalendarException failure(HttpStatusCode status, boolean tokenEndpoint) {
        int code = status.value();
        if (code == 401 || (tokenEndpoint && code == 403)) {
            // The token (or, at the token endpoint, the grant) is refused
            return new CalendarException(CalendarException.AUTH, false, code);
        }
        if (code == 429 || code >= 500 || code == 408) {
            return new CalendarException(CalendarException.UNAVAILABLE, true, code);
        }
        // 400 on the token endpoint means a bad or expired grant; on Graph (also 403) a request it refuses
        return new CalendarException(
                code == 400 && tokenEndpoint ? CalendarException.AUTH : CalendarException.REJECTED, false, code);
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
}
