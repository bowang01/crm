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
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Decides what one pending meeting needs in Outlook and does it (docs/adr/0009): create, change, remove, move
 * to another owner's calendar, or nothing when the owner has no connection. It holds no transaction and no
 * state; the job around it claims the meeting and stores the result.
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

    private final CalendarClient calendarClient;
    private final AccessSource accessSource;

    MeetingEventWriter(CalendarClient calendarClient, AccessSource accessSource) {
        this.calendarClient = calendarClient;
        this.accessSource = accessSource;
    }

    Result write(PendingMeeting meeting) {
        // What Outlook holds for this meeting now; changes as the steps below succeed
        Optional<String> eventId = meeting.eventId();
        Optional<UUID> eventUser = meeting.calendarUserId();
        Optional<String> joinUrl = meeting.joinUrl();
        // Whose token the call in progress uses, to forget it when the service refuses it
        UUID tokenUser = meeting.ownerId();
        try {
            if (meeting.deleted()) {
                tokenUser = eventUser.orElse(tokenUser);
                removeEvent(meeting.id(), eventId, eventUser);
                return new Result(
                        Outcome.NOT_IN_CALENDAR,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty());
            }
            if (eventId.isPresent() && eventUser.isPresent() && !eventUser.get().equals(meeting.ownerId())) {
                // Handed over: the event leaves the old owner's calendar first
                tokenUser = eventUser.get();
                removeEvent(meeting.id(), eventId, eventUser);
                eventId = Optional.empty();
                eventUser = Optional.empty();
                joinUrl = Optional.empty();
                tokenUser = meeting.ownerId();
            }
            Access access = accessSource.accessFor(meeting.ownerId());
            switch (access.kind()) {
                case NOT_CONNECTED:
                    return new Result(Outcome.NOT_IN_CALENDAR, eventId, eventUser, joinUrl, Optional.empty());
                case NEEDS_RECONNECT:
                    return new Result(Outcome.FAILED, eventId, eventUser, joinUrl, Optional.of(RECONNECT_NEEDED));
                default:
                    break;
            }
            CalendarEvent event = toEvent(meeting);
            EventResult written = null;
            if (eventId.isPresent()) {
                written = calendarClient
                        .updateEvent(access.token(), eventId.get(), event, joinUrl.isPresent())
                        .orElse(null);
            }
            if (written == null) {
                written = calendarClient.createEvent(access.token(), event);
            }
            return new Result(
                    Outcome.SYNCED,
                    Optional.of(written.eventId()),
                    Optional.of(meeting.ownerId()),
                    meeting.online() ? written.joinUrl() : Optional.empty(),
                    Optional.empty());
        } catch (CalendarException e) {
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
                        joinUrl,
                        Optional.of(RECONNECT_NEEDED));
            }
            return new Result(
                    giveUp ? Outcome.FAILED : Outcome.RETRY, eventId, eventUser, joinUrl, Optional.of(e.code()));
        }
    }

    /** Removes an event that is no longer wanted, after the meeting row it belonged to was purged. Never throws. */
    void discard(UUID userId, String eventId) {
        try {
            Access access = accessSource.accessFor(userId);
            if (access.kind() == Access.Kind.READY) {
                calendarClient.deleteEvent(access.token(), eventId);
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

    /**
     * Removes the event from the calendar that holds it. Nothing to do when there is none; when its owner's
     * connection does not work the event cannot be removed, which is logged (ids only) and then left to them.
     */
    private void removeEvent(UUID meetingId, Optional<String> eventId, Optional<UUID> eventUser) {
        if (eventId.isEmpty() || eventUser.isEmpty()) {
            return;
        }
        Access access = accessSource.accessFor(eventUser.get());
        if (access.kind() == Access.Kind.READY) {
            calendarClient.deleteEvent(access.token(), eventId.get());
        } else {
            LOG.warn(
                    "The event of meeting {} stays in the calendar of member {}: {}",
                    meetingId,
                    eventUser.get(),
                    access.kind());
        }
    }

    static CalendarEvent toEvent(PendingMeeting meeting) {
        return new CalendarEvent(
                meeting.id().toString(),
                meeting.title(),
                meeting.startsAt(),
                meeting.startsAt().plus(Duration.ofMinutes(meeting.durationMinutes())),
                meeting.place(),
                meeting.attendees(),
                meeting.note(),
                meeting.online());
    }
}
