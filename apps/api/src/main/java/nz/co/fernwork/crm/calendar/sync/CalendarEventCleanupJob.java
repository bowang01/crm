package nz.co.fernwork.crm.calendar.sync;

import java.util.UUID;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService;
import nz.co.fernwork.crm.calendar.connection.CalendarConnectionService.Access;
import nz.co.fernwork.crm.calendar.provider.CalendarClients;
import nz.co.fernwork.crm.calendar.provider.CalendarException;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.jobrunr.jobs.annotations.Job;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Removes one event from a member's calendar (Outlook or Google) after the meeting it belonged to was purged from the CRM
 * (docs/adr/0009, "Privacy"). The meeting row is gone, so the job carries what it needs: the tenant, the
 * member whose calendar holds the event, and the event id. Safe to repeat: an event that is gone is a success.
 * JobRunr tries again after trouble that may pass.
 */
@Component
public class CalendarEventCleanupJob {

    private static final Logger LOG = LoggerFactory.getLogger(CalendarEventCleanupJob.class);

    private final TenantTransactionRunner tenantTransactionRunner;
    private final CalendarConnectionService calendarConnectionService;
    private final CalendarClients calendarClients;

    CalendarEventCleanupJob(
            TenantTransactionRunner tenantTransactionRunner,
            CalendarConnectionService calendarConnectionService,
            CalendarClients calendarClients) {
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.calendarConnectionService = calendarConnectionService;
        this.calendarClients = calendarClients;
    }

    @Job(name = "Remove a purged meeting from the calendar")
    public void deleteEvent(UUID tenantId, UUID userId, String eventId) {
        Access access = tenantTransactionRunner.inTenant(tenantId, () -> calendarConnectionService.accessFor(userId));
        if (access.kind() != Access.Kind.READY) {
            // No connection or a refused one: the member has to remove the event by hand
            LOG.warn("Event of a purged meeting stays in the calendar of member {}: {}", userId, access.kind());
            return;
        }
        try {
            calendarClients.of(access.provider().orElseThrow()).deleteEvent(access.token(), eventId);
        } catch (CalendarException e) {
            if (!e.retryable()) {
                LOG.warn("Event of a purged meeting not removed (code {})", e.code());
                return;
            }
            throw e;
        }
    }
}
