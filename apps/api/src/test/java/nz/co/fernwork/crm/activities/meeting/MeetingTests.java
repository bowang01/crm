package nz.co.fernwork.crm.activities.meeting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.meeting.Meeting.Details;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class MeetingTests {

    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");

    @Test
    void aPlannedMeetingHoldsItsRecordAndOwner() {
        UUID owner = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID lead = UUID.randomUUID();

        Meeting meeting =
                Meeting.plan(customer, Optional.of(lead), Optional.empty(), details(60), owner, Optional.empty());

        assertThat(meeting.getOwnerId()).isEqualTo(owner);
        assertThat(meeting.getCustomerId()).isEqualTo(customer);
        assertThat(meeting.getLeadId()).contains(lead);
        assertThat(meeting.getProjectId()).isEmpty();
        assertThat(meeting.getType()).isEqualTo(MeetingType.SITE);
        assertThat(meeting.getStartsAt()).isEqualTo(NOW);
    }

    @Test
    void theDurationIsFiveMinutesUpToADay() {
        new Details(MeetingType.PHONE, "Call", NOW, 5, Optional.empty(), List.of(), Optional.empty());
        new Details(MeetingType.PHONE, "Call", NOW, 1440, Optional.empty(), List.of(), Optional.empty());
        assertValidationFailed(() -> details(4));
        assertValidationFailed(() -> details(1441));
        assertValidationFailed(() -> details(0));
        assertValidationFailed(() -> details(-30));
    }

    @Test
    void aPlannedMeetingCanBeEditedButADoneOneCannot() {
        Meeting meeting = planned();

        meeting.edit(new Details(
                MeetingType.TEAMS,
                "Renamed",
                NOW.plusSeconds(60),
                30,
                Optional.of("Online"),
                List.of("a@example.com"),
                Optional.empty()));

        assertThat(meeting.getType()).isEqualTo(MeetingType.TEAMS);
        assertThat(meeting.getStartsAt()).isEqualTo(NOW.plusSeconds(60));
        meeting.markDone(NOW);
        assertConflict(() -> meeting.edit(details(30)));
    }

    @Test
    void aMeetingCanBeMarkedDoneOnlyOnce() {
        Meeting meeting = planned();

        meeting.markDone(NOW);

        assertConflict(() -> meeting.markDone(NOW));
    }

    private static Meeting planned() {
        return Meeting.plan(
                UUID.randomUUID(),
                Optional.empty(),
                Optional.empty(),
                details(60),
                UUID.randomUUID(),
                Optional.empty());
    }

    private static Details details(int minutes) {
        return new Details(MeetingType.SITE, "Site visit", NOW, minutes, Optional.empty(), List.of(), Optional.empty());
    }

    private static void assertValidationFailed(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    private static void assertConflict(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
    }

    @Test
    void aNewOrChangedMeetingWaitsForTheOutlookSync() {
        Meeting meeting = planned();
        assertThat(meeting.getCalendarSyncState()).isEqualTo(CalendarSyncState.PENDING);

        meeting.edit(details(30));

        assertThat(meeting.getCalendarSyncState()).isEqualTo(CalendarSyncState.PENDING);
    }

    @Test
    void aMeetingWithoutAnEventNeedsNoSyncWhenDeleted() {
        Meeting meeting = planned();

        meeting.delete(NOW);

        assertThat(meeting.getDeletedAt()).contains(NOW);
    }
}
