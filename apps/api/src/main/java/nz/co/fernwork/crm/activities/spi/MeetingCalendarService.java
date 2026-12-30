package nz.co.fernwork.crm.activities.spi;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the calendar module reads and writes of meetings to keep the members' calendars in step (docs/adr/0009, docs/adr/0018). Plain SQL
 * with the tenant condition written out: meetings that were deleted still have to be removed from the calendar,
 * and a sync job has no signed-in member. The sync columns are written here and nowhere else; none of these
 * writes changes {@code version}, so a member's edit made while a sync runs is not refused.
 */
@Service
public class MeetingCalendarService {

    /** Syncing for longer than this means the job died; the meeting is taken again. */
    static final long STALE_MINUTES = 10;

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {};

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;
    private final AuditLogService auditLogService;
    private final Clock clock;

    MeetingCalendarService(
            JdbcClient jdbcClient,
            JsonMapper jsonMapper,
            CurrentUser currentUser,
            AuditLogService auditLogService,
            Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.auditLogService = auditLogService;
        this.clock = clock;
    }

    /** A meeting that has to be written to, or removed from, its owner's calendar. */
    public record PendingMeeting(
            UUID id,
            UUID ownerId,
            Optional<UUID> calendarUserId,
            Optional<String> eventId,
            Optional<String> joinUrl,
            Optional<String> calendarProvider,
            boolean deleted,
            String type,
            String title,
            Instant startsAt,
            int durationMinutes,
            Optional<String> place,
            List<String> attendees,
            Optional<String> note,
            int attempts) {}

    /** How a write to Outlook ended. */
    public enum Outcome {
        /** The event is as the meeting. */
        SYNCED,
        /** Nothing is in Outlook and nothing has to be: no connection, or the meeting is gone. */
        NOT_IN_CALENDAR,
        /** Outlook refused it for good; the member can retry. */
        FAILED,
        /** Outlook or the network failed for now; the next pass tries again. */
        RETRY
    }

    /**
     * What the sync job found out; the event columns are written as given (empty clears them). calendarProvider
     * says whose calendar holds the event (MICROSOFT or GOOGLE) and is there whenever eventId is.
     */
    public record Result(
            Outcome outcome,
            Optional<String> eventId,
            Optional<UUID> calendarUserId,
            Optional<String> calendarProvider,
            Optional<String> joinUrl,
            Optional<String> error,
            Optional<String> etag) {

        /** A result without an etag: Outlook, and every outcome that wrote nothing. */
        public Result(
                Outcome outcome,
                Optional<String> eventId,
                Optional<UUID> calendarUserId,
                Optional<String> calendarProvider,
                Optional<String> joinUrl,
                Optional<String> error) {
            this(outcome, eventId, calendarUserId, calendarProvider, joinUrl, error, Optional.empty());
        }
    }

    /**
     * A change made in Google to the event of a meeting, read back (docs/adr/0020). Empty title, start or
     * duration keep the meeting's own: Google sent none (an all-day event has no time). Place, note and attendees
     * are written as given, because Google leaves out a field that was cleared. {@code updatedAt} is when Google
     * last changed the event: a change from before the CRM's last write is stale and not applied.
     */
    public record CalendarChange(
            String eventId,
            Optional<String> etag,
            boolean cancelled,
            Optional<String> title,
            Optional<Instant> startsAt,
            Optional<Integer> durationMinutes,
            Optional<String> place,
            List<String> attendees,
            Optional<String> note,
            Optional<String> joinUrl,
            Optional<Instant> updatedAt) {}

    /** What reading changes back did, in numbers only. */
    public record AppliedChanges(int changed, int deleted, int detached) {}

    /**
     * The tenants that have meetings waiting for the sync job: pending ones, and those whose sync died. A sync
     * that is still running does not count, so a slow tenant is not queued again every minute. Reads tenant ids
     * only, across all tenants.
     */
    public List<UUID> tenantsWithPendingMeetings() {
        return jdbcClient
                .sql("""
                        select distinct tenant_id from meetings
                        where (calendar_sync_state = 'PENDING'
                           or (calendar_sync_state = 'SYNCING' and updated_at < :stale))
                          and (calendar_claimed_at is null or calendar_claimed_at < :stale)
                          and tenant_id in (select id from tenants where deleted_at is null and status <> 'SUSPENDED')
                        """)
                .param("stale", utc(clock.instant().minusSeconds(STALE_MINUTES * 60)))
                .query(UUID.class)
                .list();
    }

    /**
     * Takes up to {@code limit} meetings of the tenant for the sync job: the pending ones, and those whose
     * sync died. Two jobs at once take different meetings. The claim stays on the meeting until {@link #record}:
     * the write happens outside this transaction, so a meeting edited meanwhile (PENDING again) is not taken by
     * another job, which would make a second event; it is taken once the running write is recorded.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<PendingMeeting> claimPending(UUID tenantId, int limit) {
        Instant now = clock.instant();
        return jdbcClient
                .sql("""
                        update meetings set calendar_sync_state = 'SYNCING', updated_at = :now,
                                            calendar_claimed_at = :now
                        where tenant_id = :tenantId and id in (
                            select id from meetings
                            where tenant_id = :tenantId
                              and (calendar_sync_state = 'PENDING'
                                   or (calendar_sync_state = 'SYNCING' and updated_at < :stale))
                              and (calendar_claimed_at is null or calendar_claimed_at < :stale)
                            order by updated_at
                            limit :limit
                            for update skip locked)
                        returning id, owner_id, calendar_user_id, calendar_event_id, join_url, calendar_provider,
                                  deleted_at is not null, type, title, starts_at, duration_minutes,
                                  place, attendees::text, note, calendar_attempts
                        """)
                .param("tenantId", tenantId)
                .param("now", utc(now))
                .param("stale", utc(now.minusSeconds(STALE_MINUTES * 60)))
                .param("limit", limit)
                .query((rs, row) -> new PendingMeeting(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        Optional.ofNullable(rs.getObject(3, UUID.class)),
                        Optional.ofNullable(rs.getString(4)),
                        Optional.ofNullable(rs.getString(5)),
                        Optional.ofNullable(rs.getString(6)),
                        rs.getBoolean(7),
                        rs.getString(8),
                        rs.getString(9),
                        rs.getObject(10, OffsetDateTime.class).toInstant(),
                        rs.getInt(11),
                        Optional.ofNullable(rs.getString(12)),
                        attendees(rs.getString(13)),
                        Optional.ofNullable(rs.getString(14)),
                        rs.getInt(15)))
                .list();
    }

    /**
     * Writes what the sync job did. The event columns are always written, so an event that was made is never
     * lost; the state only changes when the meeting was not changed again meanwhile (then it stays PENDING).
     * Returns how many rows were written: 0 means the meeting is gone (purged), and an event made meanwhile has
     * to be removed by the caller.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int record(UUID tenantId, UUID meetingId, Result result) {
        String state = switch (result.outcome()) {
            case SYNCED -> "SYNCED";
            case NOT_IN_CALENDAR -> "NONE";
            case FAILED -> "FAILED";
            case RETRY -> "PENDING";
        };
        return jdbcClient
                .sql("""
                        update meetings set
                            calendar_event_id = :eventId, calendar_user_id = :userId, join_url = :joinUrl,
                            calendar_provider = :provider, calendar_event_etag = :etag,
                            calendar_claimed_at = null,
                            calendar_written_at = case when calendar_sync_state = 'SYNCING'
                                                            and cast(:state as varchar) = 'SYNCED' then :now
                                                       else calendar_written_at end,
                            calendar_sync_state = case when calendar_sync_state = 'SYNCING' then :state
                                                       else calendar_sync_state end,
                            calendar_error = case when calendar_sync_state = 'SYNCING' then :error
                                                  else calendar_error end,
                            calendar_attempts = case when calendar_sync_state <> 'SYNCING' then calendar_attempts
                                                     when cast(:state as varchar) = 'PENDING' then calendar_attempts + 1
                                                     else 0 end
                        where tenant_id = :tenantId and id = :id
                        """)
                .param("tenantId", tenantId)
                .param("id", meetingId)
                .param("eventId", result.eventId().orElse(null))
                .param("userId", result.calendarUserId().orElse(null))
                .param(
                        "provider",
                        result.eventId().isPresent() ? result.calendarProvider().orElse(null) : null)
                .param("joinUrl", result.joinUrl().orElse(null))
                .param("etag", result.eventId().isPresent() ? result.etag().orElse(null) : null)
                .param("now", utc(clock.instant()))
                .param("state", state)
                .param("error", result.error().orElse(null))
                .update();
    }

    /**
     * Applies changes made in a member's Google calendar to the meetings whose events they are (docs/adr/0020).
     * Runs inside the tenant (the pull job). A meeting takes a change only when it is planned, not deleted and
     * in step with its event (SYNCED): while a change of the CRM waits to be written, the CRM wins and its write
     * overwrites the event. A change that holds what the meeting already holds (the CRM's own write read back)
     * changes nothing. Applying bumps {@code version}, so a member's open form is refused as changed meanwhile.
     * A cancelled event deletes its planned meeting and only detaches a done one, whose history stays.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public AppliedChanges applyRemoteChanges(UUID tenantId, UUID userId, List<CalendarChange> changes) {
        int changed = 0;
        int deleted = 0;
        int detached = 0;
        OffsetDateTime now = utc(clock.instant());
        for (CalendarChange change : changes) {
            if (change.cancelled()) {
                List<UUID> gone = deleteCancelled(tenantId, userId, change, now);
                for (UUID meetingId : gone) {
                    // The member whose calendar deleted the event did it
                    auditLogService.recordDelete(userId, "meetings", meetingId);
                }
                deleted += gone.size();
                detached += detachDone(tenantId, userId, change, now);
            } else {
                int rows = applyChange(tenantId, userId, change, now);
                changed += rows;
                rememberEtag(tenantId, userId, change);
            }
        }
        return new AppliedChanges(changed, deleted, detached);
    }

    /**
     * When a meeting follows a change of its Google event: the event of this member's calendar, a meeting in step
     * with it (SYNCED), a change that is not the CRM's own write read back (another etag) and not older than the
     * CRM's last write (a change listed before that write and applied after it is stale).
     */
    private static final String FOLLOWS_CHANGE = """
            tenant_id = :tenantId and calendar_user_id = :userId and calendar_event_id = :eventId
              and calendar_provider = 'GOOGLE' and deleted_at is null and calendar_sync_state = 'SYNCED'
              and calendar_event_etag is distinct from cast(:etag as varchar)
              and (cast(:updatedAt as timestamptz) is null or calendar_written_at is null
                   or cast(:updatedAt as timestamptz) > calendar_written_at)""";

    private JdbcClient.StatementSpec change(String sql, UUID tenantId, UUID userId, CalendarChange change) {
        return jdbcClient
                .sql(sql.formatted(FOLLOWS_CHANGE))
                .param("tenantId", tenantId)
                .param("userId", userId)
                .param("eventId", change.eventId())
                .param("etag", change.etag().orElse(null))
                .param(
                        "updatedAt",
                        change.updatedAt().map(MeetingCalendarService::utc).orElse(null));
    }

    private int applyChange(UUID tenantId, UUID userId, CalendarChange change, OffsetDateTime now) {
        // A Meet link counts for a Google Meet only: the type stays the CRM's, and another type has no link
        return change("""
                        update meetings set
                            title = coalesce(cast(:title as varchar), title),
                            starts_at = coalesce(cast(:startsAt as timestamptz), starts_at),
                            duration_minutes = coalesce(cast(:duration as integer), duration_minutes),
                            place = cast(:place as varchar), attendees = cast(:attendees as jsonb),
                            note = cast(:note as text),
                            join_url = case when type = 'MEET' then coalesce(cast(:joinUrl as varchar), join_url)
                                            else join_url end,
                            calendar_event_etag = cast(:etag as varchar),
                            version = version + 1, updated_at = :now
                        where %s
                          and done_at is null
                          and (coalesce(cast(:title as varchar), title),
                               coalesce(cast(:startsAt as timestamptz), starts_at),
                               coalesce(cast(:duration as integer), duration_minutes),
                               cast(:place as varchar), cast(:attendees as jsonb), cast(:note as text))
                              is distinct from (title, starts_at, duration_minutes, place, attendees, note)
                        """, tenantId, userId, change)
                .param("title", change.title().orElse(null))
                .param(
                        "startsAt",
                        change.startsAt().map(MeetingCalendarService::utc).orElse(null))
                .param("duration", change.durationMinutes().orElse(null))
                .param("place", change.place().orElse(null))
                .param("attendees", jsonMapper.writeValueAsString(change.attendees()))
                .param("note", change.note().orElse(null))
                .param("joinUrl", change.joinUrl().orElse(null))
                .param("now", now)
                .update();
    }

    /**
     * A change that held what the meeting already holds (the CRM's own write read back) keeps its etag, so the
     * next read of the same event is skipped by it. Changes nothing a member sees, so no version.
     */
    private void rememberEtag(UUID tenantId, UUID userId, CalendarChange change) {
        if (change.etag().isEmpty()) {
            return;
        }
        change("""
                        update meetings set calendar_event_etag = cast(:etag as varchar)
                        where %s
                          and done_at is null
                        """, tenantId, userId, change).update();
    }

    /** A planned meeting whose event was deleted in Google is deleted too; its event is gone, so nothing is queued. */
    private List<UUID> deleteCancelled(UUID tenantId, UUID userId, CalendarChange change, OffsetDateTime now) {
        return change("""
                        update meetings set
                            deleted_at = :now, calendar_event_id = null, calendar_user_id = null,
                            calendar_provider = null, calendar_event_etag = null, join_url = null,
                            calendar_sync_state = 'NONE', calendar_error = null, calendar_attempts = 0,
                            version = version + 1, updated_at = :now
                        where %s
                          and done_at is null
                        returning id
                        """, tenantId, userId, change)
                .param("now", now)
                .query(UUID.class)
                .list();
    }

    /** A done meeting stays as a record of what happened; it only no longer points at the deleted event. */
    private int detachDone(UUID tenantId, UUID userId, CalendarChange change, OffsetDateTime now) {
        return change("""
                        update meetings set
                            calendar_event_id = null, calendar_user_id = null, calendar_provider = null,
                            calendar_event_etag = null, join_url = null, calendar_sync_state = 'NONE',
                            calendar_error = null, calendar_attempts = 0, updated_at = :now
                        where %s
                          and done_at is not null
                        """, tenantId, userId, change).param("now", now).update();
    }

    /** A member connected Outlook: their planned meetings still to come are written now. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void requestSyncOfUpcoming(UUID userId) {
        UUID tenantId = currentUser.requireMember().tenantId();
        Instant now = clock.instant();
        jdbcClient
                .sql("""
                        update meetings set calendar_sync_state = 'PENDING', calendar_attempts = 0,
                                            calendar_error = null, updated_at = :now
                        where tenant_id = :tenantId and owner_id = :userId and done_at is null
                          and deleted_at is null and starts_at > :now
                          and calendar_sync_state in ('NONE', 'FAILED')
                        """)
                .param("tenantId", tenantId)
                .param("userId", userId)
                .param("now", utc(now))
                .update();
    }

    /** A member disconnected Outlook: their meetings no longer point at events there. The events stay. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void detachUser(UUID userId) {
        UUID tenantId = currentUser.requireMember().tenantId();
        jdbcClient.sql("""
                        update meetings set calendar_event_id = null, calendar_user_id = null,
                                            calendar_event_etag = null,
                                            calendar_provider = null, calendar_sync_state = 'NONE', calendar_error = null,
                                            calendar_attempts = 0
                        where tenant_id = :tenantId and calendar_user_id = :userId
                        """).param("tenantId", tenantId).param("userId", userId).update();
    }

    private List<String> attendees(String json) {
        return jsonMapper.readValue(json, STRINGS);
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
