package nz.co.fernwork.crm.campaigns.campaign;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

public enum CampaignRepeat {
    ONCE,
    WEEKLY,
    MONTHLY;

    /** Calculate from the original local date and time, including after shorter months and DST. */
    Optional<Instant> next(Instant first, Instant after, ZoneId zone) {
        if (first.isAfter(after)) {
            return Optional.of(first);
        }
        if (this == ONCE) {
            return Optional.empty();
        }
        ZonedDateTime start = first.atZone(zone);
        var today = after.atZone(zone).toLocalDate();
        long steps = this == WEEKLY
                ? ChronoUnit.DAYS.between(start.toLocalDate(), today) / 7
                : ChronoUnit.MONTHS.between(start.toLocalDate().withDayOfMonth(1), today.withDayOfMonth(1));
        Instant candidate = occurrence(start, steps, zone);
        return Optional.of(candidate.isAfter(after) ? candidate : occurrence(start, steps + 1, zone));
    }

    private Instant occurrence(ZonedDateTime start, long steps, ZoneId zone) {
        var local = start.toLocalDateTime();
        // Always start from the original wall time, including when a DST gap shifts one occurrence.
        return (this == WEEKLY ? local.plusWeeks(steps) : local.plusMonths(steps))
                .atZone(zone)
                .toInstant();
    }
}
