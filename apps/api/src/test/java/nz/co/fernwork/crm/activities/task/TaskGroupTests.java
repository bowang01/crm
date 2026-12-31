package nz.co.fernwork.crm.activities.task;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TaskGroupTests {

    private static final ZoneId AUCKLAND = ZoneId.of("Pacific/Auckland");
    // 2026-12-19 10:00 in Auckland (NZDT, UTC+13)
    private static final Instant NOW = Instant.parse("2026-12-18T21:00:00Z");

    @Test
    void noDueDateIsNone() {
        assertThat(TaskGroup.of(Optional.empty(), NOW, AUCKLAND)).isEqualTo(TaskGroup.NONE);
    }

    @Test
    void theGroupFollowsTheDayInTheTenantZone() {
        // Today in Auckland (19th) runs from 2026-12-18T11:00Z to 2026-12-19T10:59:59Z
        assertThat(group("2026-12-18T10:59:59Z")).isEqualTo(TaskGroup.OVERDUE);
        assertThat(group("2026-12-18T11:00:00Z")).isEqualTo(TaskGroup.TODAY);
        assertThat(group("2026-12-19T10:59:59Z")).isEqualTo(TaskGroup.TODAY);
        assertThat(group("2026-12-19T11:00:00Z")).isEqualTo(TaskGroup.WEEK);
        // Seven days ahead (the 26th) is still this week, the 27th is later
        assertThat(group("2026-12-26T10:59:59Z")).isEqualTo(TaskGroup.WEEK);
        assertThat(group("2026-12-26T11:00:00Z")).isEqualTo(TaskGroup.LATER);
    }

    @Test
    void aDueTimeAlreadyPastTodayStillCountsAsTodayNotOverdue() {
        assertThat(TaskGroup.of(Optional.of(NOW.minusSeconds(3600)), NOW, AUCKLAND))
                .isEqualTo(TaskGroup.TODAY);
    }

    @Test
    void theUtcDateDiffersFromTheTenantDate() {
        // Now is the 18th in UTC but the 19th in Auckland; this due time is the 19th in both
        Instant due = Instant.parse("2026-12-19T00:00:00Z");
        assertThat(TaskGroup.of(Optional.of(due), NOW, ZoneId.of("UTC"))).isEqualTo(TaskGroup.WEEK);
        assertThat(TaskGroup.of(Optional.of(due), NOW, AUCKLAND)).isEqualTo(TaskGroup.TODAY);
    }

    @Test
    void theWeekCountsCalendarDaysAcrossTheDaylightSavingEnd() {
        // NZ summer time ends on 2027-04-04 at 03:00 (clocks back to 02:00); that day has 25 hours.
        // Now is Saturday 2027-04-03 10:00 NZDT = 2027-04-02T21:00Z
        Instant now = Instant.parse("2027-04-02T21:00:00Z");
        // Due 2027-04-10 23:59:59 NZST (UTC+12) = 2027-04-10T11:59:59Z: 7 calendar days ahead, still this week
        assertThat(TaskGroup.of(Optional.of(Instant.parse("2027-04-10T11:59:59Z")), now, AUCKLAND))
                .isEqualTo(TaskGroup.WEEK);
        // The next second is 2027-04-11 in Auckland: later
        assertThat(TaskGroup.of(Optional.of(Instant.parse("2027-04-10T12:00:00Z")), now, AUCKLAND))
                .isEqualTo(TaskGroup.LATER);
    }

    @Test
    void theWeekCountsCalendarDaysAcrossTheDaylightSavingStart() {
        // NZ summer time starts on 2027-09-26 at 02:00 (clocks forward to 03:00); that day has 23 hours.
        // Now is 2027-09-25 10:00 NZST (UTC+12) = 2027-09-24T22:00Z
        Instant now = Instant.parse("2027-09-24T22:00:00Z");
        // Due 2027-10-02 23:59:59 NZDT (UTC+13) = 2027-10-02T10:59:59Z: 7 days ahead
        assertThat(TaskGroup.of(Optional.of(Instant.parse("2027-10-02T10:59:59Z")), now, AUCKLAND))
                .isEqualTo(TaskGroup.WEEK);
        assertThat(TaskGroup.of(Optional.of(Instant.parse("2027-10-02T11:00:00Z")), now, AUCKLAND))
                .isEqualTo(TaskGroup.LATER);
    }

    private static TaskGroup group(String due) {
        return TaskGroup.of(Optional.of(Instant.parse(due)), NOW, AUCKLAND);
    }
}
