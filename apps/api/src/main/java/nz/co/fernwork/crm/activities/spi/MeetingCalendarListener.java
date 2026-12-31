package nz.co.fernwork.crm.activities.spi;

import java.util.UUID;

/**
 * Told when a member's change leaves a meeting waiting to be written to its owner's calendar (docs/adr/0020), so
 * the write can start at once instead of with the next minute. Implemented by the calendar module; called inside
 * the transaction of the change, the write itself starts after the commit. The job every minute still picks up
 * whatever this misses.
 */
public interface MeetingCalendarListener {

    void meetingWaitsForCalendar(UUID tenantId);
}
