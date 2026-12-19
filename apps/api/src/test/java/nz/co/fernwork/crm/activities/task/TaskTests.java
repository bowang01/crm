package nz.co.fernwork.crm.activities.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.task.Task.Details;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

class TaskTests {

    private static final Instant NOW = Instant.parse("2026-12-19T00:00:00Z");

    @Test
    void aNewTaskIsOpenAndAssignedToTheAssignee() {
        UUID assignee = UUID.randomUUID();
        UUID customer = UUID.randomUUID();

        Task task = Task.add(
                customer,
                Optional.empty(),
                Optional.empty(),
                details(Optional.empty(), Optional.empty()),
                assignee,
                Optional.empty());

        assertThat(task.getOwnerId()).isEqualTo(assignee);
        assertThat(task.getCustomerId()).isEqualTo(customer);
        assertThat(task.getLeadId()).isEmpty();
        assertThat(task.getProjectId()).isEmpty();
    }

    @Test
    void aReminderAfterTheDueTimeIsRefusedButEqualOrEarlierIsFine() {
        Instant due = NOW.plusSeconds(3600);

        new Details("Call", Optional.empty(), Optional.of(due), Optional.of(due));
        new Details("Call", Optional.empty(), Optional.of(due), Optional.of(due.minusSeconds(1)));
        new Details("Call", Optional.empty(), Optional.empty(), Optional.of(due));
        assertValidationFailed(
                () -> new Details("Call", Optional.empty(), Optional.of(due), Optional.of(due.plusSeconds(1))));
    }

    @Test
    void completingAndReopeningAreRefusedWhenAlreadyInThatState() {
        Task task = open();

        assertConflict(task::reopen);
        task.complete(NOW);
        assertConflict(() -> task.complete(NOW));
        task.reopen();
        assertConflict(task::reopen);
        task.complete(NOW);
    }

    @Test
    void reassigningChangesTheOwner() {
        Task task = open();
        UUID other = UUID.randomUUID();

        task.assign(other, Optional.of(UUID.randomUUID()));

        assertThat(task.getOwnerId()).isEqualTo(other);
    }

    @Test
    void deletingKeepsTheFirstDeletionTime() {
        Task task = open();

        task.delete(NOW);
        task.delete(NOW.plusSeconds(5));

        assertThat(task.getDeletedAt()).contains(NOW);
    }

    @Test
    void editingWithAnEarlierReminderAfterDueIsRefused() {
        Task task = open();

        assertValidationFailed(() ->
                task.edit(new Details("Call", Optional.empty(), Optional.of(NOW), Optional.of(NOW.plusSeconds(1)))));
    }

    private static Task open() {
        return Task.add(
                UUID.randomUUID(),
                Optional.empty(),
                Optional.empty(),
                details(Optional.empty(), Optional.empty()),
                UUID.randomUUID(),
                Optional.empty());
    }

    private static Details details(Optional<Instant> due, Optional<Instant> remind) {
        return new Details("Call", Optional.empty(), due, remind);
    }

    private static void assertConflict(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CONFLICT));
    }

    private static void assertValidationFailed(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(
                        CrmException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
