package nz.co.fernwork.crm.activities.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.junit.jupiter.api.Test;

class ActivityTests {

    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");

    @Test
    void anActivityKeepsItsRecordsAndWriter() {
        UUID customer = UUID.randomUUID();
        UUID lead = UUID.randomUUID();
        UUID owner = UUID.randomUUID();

        Activity activity = record(customer, Optional.of(lead), NOW.minusSeconds(60), owner);

        assertThat(activity.getOwnerId()).isEqualTo(owner);
    }

    @Test
    void anActivityMayBeDatedAFewMinutesAheadButNotMore() {
        record(UUID.randomUUID(), Optional.empty(), NOW.plusSeconds(Activity.MAX_AHEAD_SECONDS), UUID.randomUUID());

        assertThatThrownBy(() -> record(
                        UUID.randomUUID(),
                        Optional.empty(),
                        NOW.plusSeconds(Activity.MAX_AHEAD_SECONDS + 1),
                        UUID.randomUUID()))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void editingChecksTheTimeAgainAndChangesTheText() {
        Activity activity = record(UUID.randomUUID(), Optional.empty(), NOW, UUID.randomUUID());

        activity.edit(ActivityType.NOTE, "Changed", NOW.minusSeconds(3600), NOW);

        assertThatThrownBy(() -> activity.edit(ActivityType.CALL, "Later", NOW.plusSeconds(3600), NOW))
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    @Test
    void deletingMarksItDeletedOnceAndKeepsTheFirstTime() {
        Activity activity = record(UUID.randomUUID(), Optional.empty(), NOW, UUID.randomUUID());
        assertThat(activity.getDeletedAt()).isEmpty();

        activity.delete(NOW);
        activity.delete(NOW.plusSeconds(10));

        assertThat(activity.getDeletedAt()).contains(NOW);
    }

    private static Activity record(UUID customer, Optional<UUID> lead, Instant occurredAt, UUID owner) {
        return Activity.record(
                customer,
                lead,
                Optional.empty(),
                ActivityType.CALL,
                "Called",
                occurredAt,
                Optional.empty(),
                NOW,
                owner,
                Optional.empty());
    }
}
