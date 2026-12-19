package nz.co.fernwork.crm.activities.task;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * A to-do on a customer, and optionally one of its leads or projects (docs/domain-model.md, "Activities,
 * tasks and meetings"). The assignee is its owner; whoever added it is its creator. It follows its lead or
 * project for access, so it has no access-scope filter of its own.
 */
@Entity
@Table(name = "tasks")
public class Task extends BaseEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "lead_id", updatable = false)
    private UUID leadId;

    @Column(name = "project_id", updatable = false)
    private UUID projectId;

    @Column(name = "title", nullable = false, length = 300)
    private String title;

    @Column(name = "description")
    private String description;

    @Column(name = "due_at")
    private Instant dueAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private TaskStatus status;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "remind_at")
    private Instant remindAt;

    @Column(name = "reminded_at")
    private Instant remindedAt;

    @Column(name = "owner_id", nullable = false)
    private UUID ownerId;

    @Column(name = "team_id")
    private UUID teamId;

    protected Task() {}

    /** What a task holds besides its record and assignee. */
    record Details(String title, Optional<String> description, Optional<Instant> dueAt, Optional<Instant> remindAt) {

        /** VALIDATION_FAILED when the reminder comes after the due time. */
        Details {
            if (dueAt.isPresent() && remindAt.isPresent() && remindAt.get().isAfter(dueAt.get())) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "The reminder cannot be after the due date");
            }
        }
    }

    static Task add(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Details details,
            UUID assigneeId,
            Optional<UUID> assigneeTeamId) {
        Task task = new Task();
        task.customerId = customerId;
        task.leadId = leadId.orElse(null);
        task.projectId = projectId.orElse(null);
        task.status = TaskStatus.OPEN;
        task.apply(details);
        task.assign(assigneeId, assigneeTeamId);
        return task;
    }

    /** Changes the text and dates; a changed reminder will be sent again. */
    void edit(Details details) {
        apply(details);
    }

    void assign(UUID assigneeId, Optional<UUID> assigneeTeamId) {
        ownerId = assigneeId;
        teamId = assigneeTeamId.orElse(null);
    }

    void complete(Instant now) {
        if (status == TaskStatus.DONE) {
            throw new CrmException(ErrorCode.CONFLICT, "The task is already done");
        }
        status = TaskStatus.DONE;
        completedAt = now;
    }

    void reopen() {
        if (status == TaskStatus.OPEN) {
            throw new CrmException(ErrorCode.CONFLICT, "The task is already open");
        }
        status = TaskStatus.OPEN;
        completedAt = null;
    }

    /** Remembers that the reminder was sent, so it is not sent again until the reminder time changes. */
    void markReminded(Instant now) {
        remindedAt = now;
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    private void apply(Details details) {
        title = details.title();
        description = details.description().orElse(null);
        dueAt = details.dueAt().orElse(null);
        Instant newRemindAt = details.remindAt().orElse(null);
        if (newRemindAt == null || !newRemindAt.equals(remindAt)) {
            remindedAt = null;
        }
        remindAt = newRemindAt;
    }

    UUID getOwnerId() {
        return ownerId;
    }

    UUID getCustomerId() {
        return customerId;
    }

    Optional<UUID> getLeadId() {
        return Optional.ofNullable(leadId);
    }

    Optional<UUID> getProjectId() {
        return Optional.ofNullable(projectId);
    }
}
