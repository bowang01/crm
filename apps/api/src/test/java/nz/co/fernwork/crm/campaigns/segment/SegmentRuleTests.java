package nz.co.fernwork.crm.campaigns.segment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import org.junit.jupiter.api.Test;

class SegmentRuleTests {

    private static final ZoneId ZONE = ZoneId.of("Pacific/Auckland");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    @Test
    void elevenToTwelveMonthsAgoRunsFromTheDayAfterTheTwelfthMonth() {
        var range = SegmentPeriod.M11_12.range(TODAY, ZONE);

        assertThat(range.from())
                .contains(LocalDate.of(2025, 12, 22).atStartOfDay(ZONE).toInstant());
        assertThat(range.until())
                .isEqualTo(LocalDate.of(2026, 1, 22).atStartOfDay(ZONE).toInstant());
    }

    @Test
    void neighbouringPeriodsMeetWithoutOverlap() {
        SegmentPeriod[] periods = SegmentPeriod.values();
        for (int i = 1; i < periods.length; i++) {
            assertThat(periods[i].range(TODAY, ZONE).until())
                    .isEqualTo(periods[i - 1].range(TODAY, ZONE).from().orElseThrow());
        }
        assertThat(SegmentPeriod.M12.range(TODAY, ZONE).from()).isEmpty();
    }

    @Test
    void statusAndCompletedProjectAreForCustomersOnly() {
        assertThatThrownBy(
                        () -> new SegmentRule(SegmentWho.EVERYONE, null, SegmentPeriod.M11_12, null, null, null, null))
                .isInstanceOf(CrmException.class);
        assertThatThrownBy(() -> new SegmentRule(SegmentWho.ENQUIRIES, UUID.randomUUID(), null, null, null, null, null))
                .isInstanceOf(CrmException.class);
    }

    @Test
    void aBlankCityIsNoCondition() {
        assertThat(new SegmentRule(SegmentWho.EVERYONE, null, null, null, null, null, "  ").city())
                .isNull();
    }
}
