package nz.co.fernwork.crm.activities.spi;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * What the calendar module reads and writes of meetings to keep Outlook in step (docs/adr/0009). Plain SQL
 * with the tenant condition written out: meetings that were deleted still have to be removed from Outlook,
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
    private final Clock clock;

    MeetingCalendarService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** A meeting that has to be written to, or removed from, Outlook. */
    public record PendingMeeting(
            UUID id,
            UUID ownerId,
            Optional<UUID> calendarUserId,
            Optional<String> eventId,
            Optional<String> joinUrl,
            boolean deleted,
            boolean online,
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

    /** What the sync job found out; the event columns are written as given (empty clears them). */
    public record Result(
            Outcome outcome,
            Optional<String> eventId,
            Optional<UUID> calendarUserId,
            Optional<String> joinUrl,
            Optional<String> error) {}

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
                          and tenant_id in (select id from tenants where deleted_at is null and status <> 'SUSPENDED')
                        """)
                .param("stale", utc(clock.instant().minusSeconds(STALE_MINUTES * 60)))
                .query(UUID.class)
                .list();
    }

    /**
     * Takes up to {@code limit} meetings of the tenant for the sync job: the pending ones, and those whose
     * sync died. Two jobs at once take different meetings.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<PendingMeeting> claimPending(UUID tenantId, int limit) {
        Instant now = clock.instant();
        return jdbcClient
                .sql("""
                        update meetings set calendar_sync_state = 'SYNCING', updated_at = :now
                        where tenant_id = :tenantId and id in (
                            select id from meetings
                            where tenant_id = :tenantId
                              and (calendar_sync_state = 'PENDING'
                                   or (calendar_sync_state = 'SYNCING' and updated_at < :stale))
                            order by updated_at
                            limit :limit
                            for update skip locked)
                        returning id, owner_id, calendar_user_id, calendar_event_id, join_url,
                                  deleted_at is not null, type = 'TEAMS', title, starts_at, duration_minutes,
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
                        rs.getBoolean(6),
                        rs.getBoolean(7),
                        rs.getString(8),
                        rs.getObject(9, OffsetDateTime.class).toInstant(),
                        rs.getInt(10),
                        Optional.ofNullable(rs.getString(11)),
                        attendees(rs.getString(12)),
                        Optional.ofNullable(rs.getString(13)),
                        rs.getInt(14)))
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
                .param("joinUrl", result.joinUrl().orElse(null))
                .param("state", state)
                .param("error", result.error().orElse(null))
                .update();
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
                                            calendar_sync_state = 'NONE', calendar_error = null,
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
