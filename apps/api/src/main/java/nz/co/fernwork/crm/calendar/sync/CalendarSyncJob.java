package nz.co.fernwork.crm.calendar.sync;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.Outcome;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.PendingMeeting;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarService.Result;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService;
import nz.co.fernwork.crm.calendar.provider.CalendarClients;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes meetings to the calendar of their owner, Outlook or Google (docs/adr/0009, docs/adr/0018). Every minute one job finds the tenants
 * that have meetings waiting; one job per tenant then takes up to {@link #BATCH_SIZE} of them. A meeting is
 * claimed in one transaction, written to the calendar outside any transaction, and its result stored in another, so
 * a slow service never holds a database connection. Two jobs at once take different meetings. Logs hold only
 * ids and codes, never a title or an address.
 */
@Component
public class CalendarSyncJob {

    private static final Logger LOG = LoggerFactory.getLogger(CalendarSyncJob.class);

    /** How many meetings one job writes; the rest follow with the next minute. */
    static final int BATCH_SIZE = 50;

    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final MeetingCalendarService meetingCalendarService;
    private final CalendarConnectionService calendarConnectionService;
    private final CalendarClients calendarClients;

    CalendarSyncJob(
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            MeetingCalendarService meetingCalendarService,
            CalendarConnectionService calendarConnectionService,
            CalendarClients calendarClients) {
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.meetingCalendarService = meetingCalendarService;
        this.calendarConnectionService = calendarConnectionService;
        this.calendarClients = calendarClients;
    }

    /** Queues one job for every tenant that has meetings waiting. */
    @Recurring(id = "calendar-sync", cron = "* * * * *")
    @Job(name = "Find the tenants with meetings to write to the calendar")
    public void queuePendingTenants() {
        for (UUID tenantId : meetingCalendarService.tenantsWithPendingMeetings()) {
            jobScheduler.enqueue(() -> syncTenant(tenantId));
        }
    }

    /** Writes the waiting meetings of one tenant. */
    @Job(name = "Write the meetings of one tenant to the calendar", retries = 0)
    public void syncTenant(UUID tenantId) {
        List<PendingMeeting> batch = tenantTransactionRunner.inTenant(
                tenantId, () -> meetingCalendarService.claimPending(tenantId, BATCH_SIZE));
        MeetingEventWriter writer = new MeetingEventWriter(
                calendarClients,
                new MeetingEventWriter.AccessSource(
                        userId -> tenantTransactionRunner.inTenant(
                                tenantId, () -> calendarConnectionService.accessFor(userId)),
                        userId -> tenantTransactionRunner.inTenant(tenantId, () -> {
                            calendarConnectionService.dropAccessToken(userId);
                            return null;
                        })));
        for (PendingMeeting meeting : batch) {
            // One failing meeting must not leave the others of the batch claimed
            try {
                syncOne(tenantId, writer, meeting);
            } catch (RuntimeException unexpected) {
                LOG.error(
                        "Meeting {} could not be stored after writing to the calendar: {}",
                        meeting.id(),
                        unexpected.getClass().getSimpleName());
            }
        }
    }

    private void syncOne(UUID tenantId, MeetingEventWriter writer, PendingMeeting meeting) {
        Result result;
        try {
            result = writer.write(meeting);
        } catch (RuntimeException unexpected) {
            LOG.error(
                    "Meeting {} could not be written to the calendar: {}",
                    meeting.id(),
                    unexpected.getClass().getSimpleName());
            result = new Result(
                    Outcome.FAILED,
                    meeting.eventId(),
                    meeting.calendarUserId(),
                    meeting.calendarProvider(),
                    meeting.joinUrl(),
                    Optional.of("INTERNAL_ERROR"));
        }
        if (result.outcome() == Outcome.FAILED || result.outcome() == Outcome.RETRY) {
            LOG.warn(
                    "Meeting {} not written to the calendar (code {})",
                    meeting.id(),
                    result.error().orElse("?"));
        }
        Result stored = result;
        int rows = tenantTransactionRunner.inTenant(
                tenantId, () -> meetingCalendarService.record(tenantId, meeting.id(), stored));
        if (rows == 0 && stored.eventId().isPresent() && stored.calendarUserId().isPresent()) {
            // The meeting was purged while its event was being written: the event must not stay behind
            writer.discard(stored.calendarUserId().get(), stored.eventId().get());
        }
    }
}
