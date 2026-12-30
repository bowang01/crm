package nz.co.fernwork.crm.calendar.sync;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.Outcome;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.PendingMeeting;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.Result;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService.Access;
import nz.co.fernwork.crm.calendar.provider.CalendarClient;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.CalendarEvent;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.EventResult;
import nz.co.fernwork.crm.calendar.provider.CalendarClients;
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides what one pending meeting needs in its owner's calendar, Outlook or Google Calendar, and does it
 * (docs/adr/0009, docs/adr/0018): create, change, remove, move to another owner's calendar, or nothing when the
 * owner has no connection. A Teams meeting gets a link only from Outlook and a Google Meet meeting only from Google.
 * It holds no transaction and no state; the job around it claims the meeting and stores the result.
 */
class MeetingEventWriter {

    private static final Logger LOG = LoggerFactory.getLogger(MeetingEventWriter.class);

    /** Failed tries after which a trouble that may pass is given up as FAILED. */
    static final int MAX_ATTEMPTS = 3;

    static final String RECONNECT_NEEDED = "RECONNECT_NEEDED";

    /**
     * Gives the access token of a member, and forgets one that the service refused. Only a refresh that the
     * service refuses (inside {@code access}) marks a connection as lost.
     */
    record AccessSource(Function<UUID, Access> access, Consumer<UUID> dropAccessToken) {
        Access accessFor(UUID userId) {
            return access.apply(userId);
        }

        void dropAccessToken(UUID userId) {
            dropAccessToken.accept(userId);
        }
    }

    private final CalendarClients calendarClients;
    private final AccessSource accessSource;

    MeetingEventWriter(CalendarClients calendarClients, AccessSource accessSource) {
        this.calendarClients = calendarClients;
        this.accessSource = accessSource;
    }

    Result write(PendingMeeting meeting) {
        // What the calendar holds for this meeting now; changes as the steps below succeed
        Optional<String> eventId = meeting.eventId();
        Optional<UUID> eventUser = meeting.calendarUserId();
        Optional<CalendarProvider> eventProvider = meeting.calendarProvider().map(CalendarProvider::valueOf);
        Optional<String> joinUrl = meeting.joinUrl();
        // Whose token the call in progress uses, to forget it when the service refuses it
        UUID tokenUser = meeting.ownerId();
        try {
            if (meeting.deleted()) {
                tokenUser = eventUser.orElse(tokenUser);
                removeEvent(meeting.id(), eventId, eventUser, eventProvider);
                return new Result(
                        Outcome.NOT_IN_CALENDAR,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty());
            }
            if (eventId.isPresent() && eventUser.isPresent() && !eventUser.get().equals(meeting.ownerId())) {
                // Handed over: the event leaves the old owner's calendar first
                tokenUser = eventUser.get();
                removeEvent(meeting.id(), eventId, eventUser, eventProvider);
                eventId = Optional.empty();
                eventUser = Optional.empty();
                eventProvider = Optional.empty();
                joinUrl = Optional.empty();
                tokenUser = meeting.ownerId();
            }
            Access access = accessSource.accessFor(meeting.ownerId());
            switch (access.kind()) {
                case NOT_CONNECTED:
                    return new Result(
                            Outcome.NOT_IN_CALENDAR,
                            eventId,
                            eventUser,
                            name(eventProvider),
                            joinUrl,
                            Optional.empty());
                case NEEDS_RECONNECT:
                    LOG.warn("Meeting {}: the owner's calendar needs connecting again", meeting.id());
                    return new Result(
                            Outcome.FAILED,
                            eventId,
                            eventUser,
                            name(eventProvider),
                            joinUrl,
                            Optional.of(RECONNECT_NEEDED));
                default:
                    break;
            }
            CalendarProvider provider = access.provider().orElseThrow();
            if (eventId.isPresent() && !eventProvider.equals(Optional.of(provider))) {
                // The event is in a calendar the owner no longer uses: it stays there, a new one is made
                eventId = Optional.empty();
                joinUrl = Optional.empty();
            }
            boolean online = online(meeting.type(), provider);
            CalendarClient client = calendarClients.of(provider);
            CalendarEvent event = toEvent(meeting, online);
            EventResult written = null;
            if (eventId.isPresent()) {
                written = client.updateEvent(access.token(), eventId.get(), event, joinUrl.isPresent())
                        .orElse(null);
            }
            if (written == null) {
                written = client.createEvent(access.token(), event);
            }
            return new Result(
                    Outcome.SYNCED,
                    Optional.of(written.eventId()),
                    Optional.of(meeting.ownerId()),
                    Optional.of(provider.name()),
                    online ? written.joinUrl() : Optional.empty(),
                    Optional.empty(),
                    written.etag());
        } catch (CalendarException e) {
            // The HTTP status says why (403: API not enabled or scope not granted); ids and codes only
            LOG.warn("Meeting {}: the calendar answered {}", meeting.id(), e.describe());
            boolean giveUp = !e.retryable() || meeting.attempts() + 1 >= MAX_ATTEMPTS;
            if (e.authFailed()) {
                // A token that looked good was refused: forget it, so the next try refreshes. When the refresh
                // is refused too, the connection is marked then (CalendarConnectionService.accessFor)
                accessSource.dropAccessToken(tokenUser);
                giveUp = meeting.attempts() + 1 >= MAX_ATTEMPTS;
                return new Result(
                        giveUp ? Outcome.FAILED : Outcome.RETRY,
                        eventId,
                        eventUser,
                        name(eventProvider),
                        joinUrl,
                        Optional.of(RECONNECT_NEEDED));
            }
            return new Result(
                    giveUp ? Outcome.FAILED : Outcome.RETRY,
                    eventId,
                    eventUser,
                    name(eventProvider),
                    joinUrl,
                    Optional.of(e.code()));
        }
    }

    /** Removes an event that is no longer wanted, after the meeting row it belonged to was purged. Never throws. */
    void discard(UUID userId, String eventId) {
        try {
            Access access = accessSource.accessFor(userId);
            if (access.kind() == Access.Kind.READY) {
                calendarClients.of(access.provider().orElseThrow()).deleteEvent(access.token(), eventId);
            } else {
                LOG.warn("An event of a purged meeting stays in the calendar of member {}: {}", userId, access.kind());
            }
        } catch (RuntimeException e) {
            LOG.warn(
                    "An event of a purged meeting stays in the calendar of member {}: {}",
                    userId,
                    e.getClass().getSimpleName());
        }
    }

    /** Whether the meeting gets an online meeting link from this calendar. */
    static boolean online(String type, CalendarProvider provider) {
        return ("TEAMS".equals(type) && provider == CalendarProvider.MICROSOFT)
                || ("MEET".equals(type) && provider == CalendarProvider.GOOGLE);
    }

    /**
     * Removes the event from the calendar that holds it. Nothing to do when there is none; when its owner's
     * connection does not work, or is now to another calendar, the event cannot be removed, which is logged (ids
     * only) and then left to them.
     */
    private void removeEvent(
            UUID meetingId, Optional<String> eventId, Optional<UUID> eventUser, Optional<CalendarProvider> provider) {
        if (eventId.isEmpty() || eventUser.isEmpty()) {
            return;
        }
        Access access = accessSource.accessFor(eventUser.get());
        if (access.kind() == Access.Kind.READY
                && (provider.isEmpty() || access.provider().equals(provider))) {
            calendarClients.of(access.provider().orElseThrow()).deleteEvent(access.token(), eventId.get());
        } else {
            LOG.warn(
                    "The event of meeting {} stays in the calendar of member {}: {}",
                    meetingId,
                    eventUser.get(),
                    access.kind());
        }
    }

    private static Optional<String> name(Optional<CalendarProvider> provider) {
        return provider.map(CalendarProvider::name);
    }

    static CalendarEvent toEvent(PendingMeeting meeting, boolean online) {
        return new CalendarEvent(
                meeting.id().toString(),
                meeting.title(),
                meeting.startsAt(),
                meeting.startsAt().plus(Duration.ofMinutes(meeting.durationMinutes())),
                meeting.place(),
                meeting.attendees(),
                meeting.note(),
                online);
    }
}
