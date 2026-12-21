package nz.co.fernwork.crm.calendar.spi;

import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.calendar.sync.CalendarEventCleanupJob;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.jobrunr.scheduling.JobScheduler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Lets the privacy purge remove the Outlook events of the meetings it deletes (docs/adr/0009). The events are
 * removed by background jobs queued when the purge has committed; the jobs carry ids only.
 */
@Service
public class CalendarCleanupService {

    private final JobScheduler jobScheduler;
    private final CalendarEventCleanupJob calendarEventCleanupJob;
    private final CurrentUser currentUser;

    CalendarCleanupService(
            JobScheduler jobScheduler, CalendarEventCleanupJob calendarEventCleanupJob, CurrentUser currentUser) {
        this.jobScheduler = jobScheduler;
        this.calendarEventCleanupJob = calendarEventCleanupJob;
        this.currentUser = currentUser;
    }

    /** An event in the calendar of a member. */
    public record EventRef(UUID calendarUserId, String eventId) {}

    /** Queues the removal of the events once the surrounding transaction has committed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteEventsAfterCommit(List<EventRef> events) {
        if (events.isEmpty()) {
            return;
        }
        UUID tenantId = currentUser.requireMember().tenantId();
        List<EventRef> copy = List.copyOf(events);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (EventRef event : copy) {
                    jobScheduler.enqueue(() ->
                            calendarEventCleanupJob.deleteEvent(tenantId, event.calendarUserId(), event.eventId()));
                }
            }
        });
    }
}
