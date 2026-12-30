package nz.co.fernwork.crm.calendar.sync;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.AppliedChanges;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.CalendarChange;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService.Access;
import nz.co.fernwork.crm.calendar.provider.CalendarClient;
import nz.co.fernwork.crm.calendar.provider.CalendarClient.ChangesPage;
import nz.co.fernwork.crm.calendar.provider.CalendarClients;
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import nz.co.fernwork.crm.calendar.provider.CalendarProvider;
import nz.co.fernwork.crm.calendar.provider.SyncTokenExpiredException;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads back the changes members made in Google Calendar to the events of their meetings (docs/adr/0020).
 * Every five minutes one job finds the tenants with a working Google connection; one job per tenant then reads
 * the changes of each such member since their sync token. Google is called outside any transaction; each page
 * is applied in a transaction of its own, and the sync token is stored only after the last page, so a job that
 * dies reads the same changes again, which is harmless. Logs hold only ids and numbers.
 */
@Component
public class CalendarPullJob {

    private static final Logger LOG = LoggerFactory.getLogger(CalendarPullJob.class);

    /** How far back the first full list of a calendar reaches. Older meetings are history. */
    static final Duration FULL_LIST_SPAN = Duration.ofDays(30);

    /** A guard against a list that never ends. */
    static final int MAX_PAGES = 100;

    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final CalendarConnectionService calendarConnectionService;
    private final MeetingCalendarService meetingCalendarService;
    private final CalendarClients calendarClients;
    private final Clock clock;

    CalendarPullJob(
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            CalendarConnectionService calendarConnectionService,
            MeetingCalendarService meetingCalendarService,
            CalendarClients calendarClients,
            Clock clock) {
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.calendarConnectionService = calendarConnectionService;
        this.meetingCalendarService = meetingCalendarService;
        this.calendarClients = calendarClients;
        this.clock = clock;
    }

    /** Queues one job for every tenant with a working Google connection. */
    @Recurring(id = "calendar-pull", cron = "*/5 * * * *")
    @Job(name = "Find the tenants whose Google calendars are read back")
    public void queueTenants() {
        for (UUID tenantId : calendarConnectionService.tenantsWithGoogleConnections()) {
            jobScheduler.enqueue(() -> pullTenant(tenantId));
        }
    }

    /** Reads back the Google calendars of the members of one tenant; the next run tries again after trouble. */
    @Job(name = "Read back the Google calendars of one tenant", retries = 0)
    public void pullTenant(UUID tenantId) {
        List<UUID> users = tenantTransactionRunner.inTenant(tenantId, calendarConnectionService::googleUsersToPull);
        for (UUID userId : users) {
            // One member's trouble must not stop the others
            try {
                pullUser(tenantId, userId);
            } catch (CalendarException e) {
                LOG.warn("Google calendar of member {} not read back ({})", userId, e.describe());
            } catch (RuntimeException unexpected) {
                LOG.error(
                        "Google calendar of member {} not read back: {}",
                        userId,
                        unexpected.getClass().getSimpleName());
            }
        }
    }

    private void pullUser(UUID tenantId, UUID userId) {
        Instant startedAt = clock.instant();
        Access access = tenantTransactionRunner.inTenant(tenantId, () -> calendarConnectionService.accessFor(userId));
        if (access.kind() != Access.Kind.READY || access.provider().orElseThrow() != CalendarProvider.GOOGLE) {
            // Not connected, or a refused refresh: accessFor marked the connection, the member sees the banner
            return;
        }
        Optional<String> syncToken =
                tenantTransactionRunner.inTenant(tenantId, () -> calendarConnectionService.syncTokenFor(userId));
        try {
            try {
                read(tenantId, userId, access.token(), syncToken, startedAt);
            } catch (SyncTokenExpiredException expired) {
                LOG.info("Sync token of member {} expired: the calendar is listed again", userId);
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    calendarConnectionService.clearSyncToken(userId);
                    return null;
                });
                read(tenantId, userId, access.token(), Optional.empty(), startedAt);
            }
        } catch (CalendarException e) {
            if (e.authFailed()) {
                // A token that looked good was refused: forget it, the next run refreshes it
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    calendarConnectionService.dropAccessToken(userId);
                    return null;
                });
            }
            throw e;
        }
    }

    private void read(UUID tenantId, UUID userId, String token, Optional<String> syncToken, Instant startedAt) {
        CalendarClient client = calendarClients.of(CalendarProvider.GOOGLE);
        Instant timeMin = startedAt.minus(FULL_LIST_SPAN);
        Optional<String> pageToken = Optional.empty();
        int changed = 0;
        int deleted = 0;
        int detached = 0;
        for (int page = 0; page < MAX_PAGES; page++) {
            ChangesPage changes = client.listChanges(token, syncToken, pageToken, timeMin);
            List<CalendarChange> batch =
                    changes.events().stream().map(RemoteChanges::toChange).toList();
            if (!batch.isEmpty()) {
                AppliedChanges applied = tenantTransactionRunner.inTenant(
                        tenantId, () -> meetingCalendarService.applyRemoteChanges(tenantId, userId, batch));
                changed += applied.changed();
                deleted += applied.deleted();
                detached += applied.detached();
            }
            if (changes.nextPageToken().isPresent()) {
                pageToken = changes.nextPageToken();
                continue;
            }
            if (changes.nextSyncToken().isPresent()) {
                String next = changes.nextSyncToken().get();
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    calendarConnectionService.storeSyncToken(userId, next, startedAt);
                    return null;
                });
            }
            if (changed + deleted + detached > 0) {
                LOG.info(
                        "Google calendar of member {}: {} meetings changed, {} deleted, {} detached",
                        userId,
                        changed,
                        deleted,
                        detached);
            }
            return;
        }
        LOG.warn(
                "Google calendar of member {}: more than {} pages, the rest waits for the next run", userId, MAX_PAGES);
    }
}
