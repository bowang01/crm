package nz.co.fernwork.crm.activities.meeting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A site visit, Teams meeting or phone call planned with a customer, and optionally one of its leads or
 * projects (docs/domain-model.md, "Activities, tasks and meetings"). It is planned until its result is saved
 * as an activity, which marks it done. It follows its lead or project for access, so it has no access-scope
 * filter of its own; owner and team are the member who holds it.
 */
@Entity
@Table(name = "meetings")
public class Meeting extends BaseEntity {

    static final int MIN_MINUTES = 5;
    static final int MAX_MINUTES = 24 * 60;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "lead_id", updatable = false)
    private UUID leadId;

    @Column(name = "project_id", updatable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private MeetingType type;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "duration_minutes", nullable = false)
    private int durationMinutes;

    @Column(name = "place", length = 500)
    private String place;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attendees", nullable = false)
    private List<String> attendees;

    @Column(name = "note")
    private String note;

    @Column(name = "done_at")
    private Instant doneAt;

    /** Written only by the calendar sync (plain SQL), never by JPA. */
    @Column(name = "calendar_event_id", insertable = false, updatable = false, length = 300)
    private String calendarEventId;

    @Column(name = "join_url", insertable = false, updatable = false, length = 500)
    private String joinUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "calendar_sync_state", nullable = false, length = 30)
    private CalendarSyncState calendarSyncState = CalendarSyncState.NONE;

    @Column(name = "calendar_error", length = 50)
    private String calendarError;

    @Column(name = "calendar_attempts", nullable = false)
    private int calendarAttempts;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "team_id")
    private UUID teamId;

    protected Meeting() {}

    /** What a meeting holds besides its record and owner. */
    record Details(
            MeetingType type,
            String title,
            Instant startsAt,
            int durationMinutes,
            Optional<String> place,
            List<String> attendees,
            Optional<String> note) {

        /** VALIDATION_FAILED unless the duration is from 5 minutes up to a day. */
        Details {
            if (durationMinutes < MIN_MINUTES || durationMinutes > MAX_MINUTES) {
                throw new CrmException(
                        ErrorCode.VALIDATION_FAILED,
                        "The duration must be from " + MIN_MINUTES + " minutes up to a day");
            }
        }
    }

    static Meeting plan(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Details details,
            UUID ownerId,
            Optional<UUID> teamId) {
        Meeting meeting = new Meeting();
        meeting.customerId = customerId;
        meeting.leadId = leadId.orElse(null);
        meeting.projectId = projectId.orElse(null);
        meeting.apply(details);
        meeting.requestCalendarSync();
        meeting.ownerId = ownerId;
        meeting.teamId = teamId.orElse(null);
        return meeting;
    }

    /** A planned meeting can be changed; one that is done is a record of what happened. */
    void edit(Details details) {
        checkPlanned();
        apply(details);
        requestCalendarSync();
    }

    /** The sync job has to write this meeting to Outlook again; also the member's "try again". */
    void requestCalendarSync() {
        calendarSyncState = CalendarSyncState.PENDING;
        calendarError = null;
        calendarAttempts = 0;
    }

    /** The result is saved as an activity; the meeting is done from now on. */
    void markDone(Instant now) {
        checkPlanned();
        doneAt = now;
    }

    /** Deleting removes the event from Outlook when there is one. */
    void delete(Instant now) {
        markDeleted(now);
        // Also while a sync is running: its result may bring an event that has to go again
        if (calendarSyncState != CalendarSyncState.NONE) {
            requestCalendarSync();
        }
    }

    private void checkPlanned() {
        if (doneAt != null) {
            throw new CrmException(ErrorCode.CONFLICT, "The meeting is already done");
        }
    }

    private void apply(Details details) {
        type = details.type();
        title = details.title();
        startsAt = details.startsAt();
        durationMinutes = details.durationMinutes();
        place = details.place().orElse(null);
        attendees = List.copyOf(details.attendees());
        note = details.note().orElse(null);
    }

    UUID getOwnerId() {
        return ownerId;
    }

    UUID getCustomerId() {
        return customerId;
    }

    Optional<UUID> getLeadId() {
        return Optional.ofNullable(leadId);
    }

    Optional<UUID> getProjectId() {
        return Optional.ofNullable(projectId);
    }

    CalendarSyncState getCalendarSyncState() {
        return calendarSyncState;
    }

    MeetingType getType() {
        return type;
    }

    Instant getStartsAt() {
        return startsAt;
    }
}
