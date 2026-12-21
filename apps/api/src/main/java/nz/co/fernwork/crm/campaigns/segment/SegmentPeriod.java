package nz.co.fernwork.crm.campaigns.segment;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

/**
 * How long ago something happened, in whole months before today in the tenant's time zone: M1_3 is one month
 * ago up to, not including, three months ago. Neighbouring periods neither overlap nor leave a gap.
 */
public enum SegmentPeriod {
    M0_1(0, 1),
    M1_3(1, 3),
    M3_6(3, 6),
    M6_11(6, 11),
    M11_12(11, 12),
    M12(12, 0);

    private final int fromMonths;
    /** 0 means no end. */
    private final int toMonths;

    SegmentPeriod(int fromMonths, int toMonths) {
        this.fromMonths = fromMonths;
        this.toMonths = toMonths;
    }

    /** The moments that fall in this period: from the start of a day up to, not including, a later one. */
    Range range(LocalDate today, ZoneId zone) {
        LocalDate latest = today.minusMonths(fromMonths);
        Optional<Instant> from = toMonths == 0
                ? Optional.empty()
                : Optional.of(today.minusMonths(toMonths)
                        .plusDays(1)
                        .atStartOfDay(zone)
                        .toInstant());
        return new Range(from, latest.plusDays(1).atStartOfDay(zone).toInstant());
    }

    /** from is inclusive and absent when the period has no end; until is exclusive. */
    record Range(Optional<Instant> from, Instant until) {}
}
