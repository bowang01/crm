package nz.co.fernwork.crm.calendar.connection;

import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService.Started;
import nz.co.fernwork.crm.calendar.connection.dto.CalendarConnectionResponse;
import nz.co.fernwork.crm.calendar.connection.dto.StartCalendarConnectionResponse;
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Connecting the signed-in member's Outlook calendar (docs/adr/0009). */
@RestController
@RequestMapping("/api/v1/integrations")
class CalendarConnectionController {

    private static final Logger LOG = LoggerFactory.getLogger(CalendarConnectionController.class);

    private static final String STATE_ATTRIBUTE = "calendar.oauth.state";
    private static final String VERIFIER_ATTRIBUTE = "calendar.oauth.verifier";
    private static final String PROVIDER_ATTRIBUTE = "calendar.oauth.provider";
    private static final String STARTED_BY_ATTRIBUTE = "calendar.oauth.startedBy";

    private final CalendarConnectionService calendarConnectionService;
    private final String publicBaseUrl;

    CalendarConnectionController(
            CalendarConnectionService calendarConnectionService,
            @Value("${crm.public-base-url:}") String publicBaseUrl) {
        this.calendarConnectionService = calendarConnectionService;
        this.publicBaseUrl = publicBaseUrl.strip().replaceAll("/+$", "");
    }

    @GetMapping("/calendar")
    CalendarConnectionResponse getCalendarConnection() {
        return calendarConnectionService.status();
    }

    /**
     * Starts connecting Outlook (MICROSOFT) or Google Calendar (GOOGLE): the answer is the address to send the
     * member to. Connecting one ends a connection to the other.
     */
    @PostMapping("/calendar/connect")
    StartCalendarConnectionResponse startCalendarConnection(
            @RequestParam(defaultValue = "MICROSOFT") CalendarProvider provider, HttpSession session) {
        Started started = calendarConnectionService.begin(provider);
        session.setAttribute(STATE_ATTRIBUTE, started.state());
        session.setAttribute(VERIFIER_ATTRIBUTE, started.codeVerifier());
        session.setAttribute(PROVIDER_ATTRIBUTE, provider.name());
        session.setAttribute(STARTED_BY_ATTRIBUTE, started.startedBy());
        return new StartCalendarConnectionResponse(started.authorizationUrl());
    }

    @DeleteMapping("/calendar")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void disconnectCalendar() {
        calendarConnectionService.disconnect();
    }

    /**
     * Where Microsoft sends the member back. It needs the same session that started the connection: the state
     * and the PKCE verifier are kept there. Always answers with a redirect to the settings page.
     */
    @GetMapping("/microsoft/callback")
    ResponseEntity<Void> finishCalendarConnection(
            @RequestParam Optional<String> code,
            @RequestParam Optional<String> state,
            @RequestParam Optional<String> error,
            HttpSession session) {
        return finish(CalendarProvider.MICROSOFT, code, state, error, session);
    }

    /** Where Google sends the member back; as for Microsoft. */
    @GetMapping("/google/callback")
    ResponseEntity<Void> finishGoogleCalendarConnection(
            @RequestParam Optional<String> code,
            @RequestParam Optional<String> state,
            @RequestParam Optional<String> error,
            HttpSession session) {
        return finish(CalendarProvider.GOOGLE, code, state, error, session);
    }

    private ResponseEntity<Void> finish(
            CalendarProvider provider,
            Optional<String> code,
            Optional<String> state,
            Optional<String> error,
            HttpSession session) {
        String expectedState = (String) session.getAttribute(STATE_ATTRIBUTE);
        String verifier = (String) session.getAttribute(VERIFIER_ATTRIBUTE);
        String startedWith = (String) session.getAttribute(PROVIDER_ATTRIBUTE);
        session.removeAttribute(STATE_ATTRIBUTE);
        session.removeAttribute(VERIFIER_ATTRIBUTE);
        String startedBy = (String) session.getAttribute(STARTED_BY_ATTRIBUTE);
        session.removeAttribute(PROVIDER_ATTRIBUTE);
        session.removeAttribute(STARTED_BY_ATTRIBUTE);
        // connected, failed, or noCalendarAccess when the member left the calendar out at consent
        String outcome = "failed";
        if (error.isEmpty()
                && provider.name().equals(startedWith)
                && code.isPresent()
                && state.isPresent()
                && expectedState != null
                && verifier != null
                && startedBy != null
                && MessageDigest.isEqual(
                        expectedState.getBytes(StandardCharsets.UTF_8),
                        state.get().getBytes(StandardCharsets.UTF_8))) {
            try {
                calendarConnectionService.complete(provider, code.get(), verifier, startedBy);
                outcome = "connected";
            } catch (CalendarException e) {
                LOG.warn("Calendar connection failed ({})", e.describe());
                if (CalendarException.SCOPE_MISSING.equals(e.code())) {
                    outcome = "noCalendarAccess";
                }
            } catch (RuntimeException e) {
                // Anything else (a double submit, the key missing): the member is still sent back to the app
                LOG.warn("Calendar connection failed: {}", e.getClass().getSimpleName());
            }
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(
                        HttpHeaders.LOCATION,
                        URI.create(publicBaseUrl + "/?calendar=" + outcome).toString())
                .build();
    }
}
