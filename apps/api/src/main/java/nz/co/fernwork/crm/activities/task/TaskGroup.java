package nz.co.fernwork.crm.activities.task;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/** Where an open task sits on the My tasks page, by its due date in the tenant's time zone. */
public enum TaskGroup {
    OVERDUE,
    TODAY,
    WEEK,
    LATER,
    NONE;

    /** Today and the next 7 days count as this week. */
    static final int WEEK_DAYS = 7;

    static TaskGroup of(Optional<Instant> dueAt, Instant now, ZoneId zone) {
        if (dueAt.isEmpty()) {
            return NONE;
        }
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate due = dueAt.get().atZone(zone).toLocalDate();
        if (due.isBefore(today)) {
            return OVERDUE;
        }
        if (due.equals(today)) {
            return TODAY;
        }
        return due.isAfter(today.plusDays(WEEK_DAYS)) ? LATER : WEEK;
    }
}
