package nz.co.fernwork.crm.calendar.sync;

import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarListener;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Starts writing a tenant's waiting meetings to the calendar right after a member's change is committed, so a
 * meeting reaches Google or Outlook within about 15 seconds (JobRunr's poll) instead of with the next minute
 * (docs/adr/0020). Running next to the minute job or twice for one tenant is harmless: a job takes only meetings
 * that wait and that no running write holds (the claim of {@code MeetingCalendarService.claimPending}), so a
 * meeting edited while its event is being written is taken after that write, never by a second job at once. The
 * minute job still picks up whatever this misses.
 */
@Component
class ImmediateSyncMeetingCalendarListener implements MeetingCalendarListener {

    private static final Logger LOG = LoggerFactory.getLogger(ImmediateSyncMeetingCalendarListener.class);

    private final JobScheduler jobScheduler;
    private final CalendarSyncJob calendarSyncJob;

    ImmediateSyncMeetingCalendarListener(JobScheduler jobScheduler, CalendarSyncJob calendarSyncJob) {
        this.jobScheduler = jobScheduler;
        this.calendarSyncJob = calendarSyncJob;
    }

    @Override
    public void meetingWaitsForCalendar(UUID tenantId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            enqueue(tenantId);
            return;
        }
        // Before the commit the job could not see the change yet, and a rolled-back change needs no write
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                enqueue(tenantId);
            }
        });
    }

    private void enqueue(UUID tenantId) {
        try {
            jobScheduler.enqueue(() -> calendarSyncJob.syncTenant(tenantId));
        } catch (RuntimeException e) {
            // The meeting is saved already: failing the member's request now would make them save it twice.
            // The minute job writes it instead.
            LOG.warn(
                    "Immediate calendar write not queued for tenant {}: {}",
                    tenantId,
                    e.getClass().getSimpleName());
        }
    }
}
