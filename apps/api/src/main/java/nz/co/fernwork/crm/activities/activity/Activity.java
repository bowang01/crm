package nz.co.fernwork.crm.activities.activity;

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
 * A call, visit, email, SMS or note on a customer, and optionally one of its leads or projects
 * (docs/domain-model.md, "Activities, tasks and meetings"). It follows its lead or project for access, so it
 * has no access-scope filter of its own; owner and team record who wrote it.
 */
@Entity
@Table(name = "activities")
public class Activity extends BaseEntity {

    /** An activity may be dated at most this far ahead of now (clock differences). */
    static final long MAX_AHEAD_SECONDS = 300;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "lead_id", updatable = false)
    private UUID leadId;

    @Column(name = "project_id", updatable = false)
    private UUID projectId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private ActivityType type;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "meeting_id", updatable = false)
    private UUID meetingId;

    @Column(name = "owner_id", nullable = false, updatable = false)
    private UUID ownerId;

    @Column(name = "team_id", updatable = false)
    private UUID teamId;

    protected Activity() {}

    static Activity record(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            ActivityType type,
            String content,
            Instant occurredAt,
            Optional<UUID> meetingId,
            Instant now,
            UUID ownerId,
            Optional<UUID> teamId) {
        checkOccurredAt(occurredAt, now);
        Activity activity = new Activity();
        activity.customerId = customerId;
        activity.leadId = leadId.orElse(null);
        activity.projectId = projectId.orElse(null);
        activity.type = type;
        activity.content = content;
        activity.occurredAt = occurredAt;
        activity.meetingId = meetingId.orElse(null);
        activity.ownerId = ownerId;
        activity.teamId = teamId.orElse(null);
        return activity;
    }

    /** What and when can be corrected by whoever wrote it. */
    void edit(ActivityType newType, String newContent, Instant newOccurredAt, Instant now) {
        checkOccurredAt(newOccurredAt, now);
        type = newType;
        content = newContent;
        occurredAt = newOccurredAt;
    }

    void delete(Instant now) {
        markDeleted(now);
    }

    private static void checkOccurredAt(Instant occurredAt, Instant now) {
        if (occurredAt.isAfter(now.plusSeconds(MAX_AHEAD_SECONDS))) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An activity cannot be in the future");
        }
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
