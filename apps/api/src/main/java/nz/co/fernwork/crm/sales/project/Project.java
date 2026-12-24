package nz.co.fernwork.crm.sales.project;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedProjectStage;
import nz.co.fernwork.crm.shared.persistence.OwnedEntity;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;

/**
 * Work for a customer (docs/domain-model.md, "Projects"). Sprint 5 creates projects only by winning a lead;
 * the board, the list, editing and projects on their own follow in Sprint 6.
 */
@Entity
@Table(name = "projects")
public class Project extends OwnedEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "lead_id", updatable = false)
    private UUID leadId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "stage_id", nullable = false)
    private UUID stageId;

    @Column(name = "enquiry_type_id")
    private UUID enquiryTypeId;

    @Column(name = "description")
    private String description;

    @Column(name = "site_address", length = 500)
    private String siteAddress;

    @Column(name = "amount", precision = 18, scale = 2)
    private BigDecimal amount;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected Project() {}

    /**
     * The project of a won lead, at the first project status. It belongs to the owner of the lead, also when
     * a colleague owns the customer.
     */
    static Project fromWonLead(WonLead lead, UUID firstStageId) {
        Project project = new Project();
        project.customerId = lead.customerId();
        project.leadId = lead.leadId();
        project.name = lead.name();
        project.stageId = firstStageId;
        project.enquiryTypeId = lead.enquiryTypeId().orElse(null);
        project.description = lead.description().orElse(null);
        project.siteAddress = lead.siteAddress().orElse(null);
        project.amount = lead.amount();
        project.dueDate = lead.dueDate().orElse(null);
        project.assignOwner(lead.ownerId(), lead.ownerTeamId());
        return project;
    }

    /** A project on its own, at the first status, for the owner of its customer. */
    static Project create(
            UUID customerId, ProjectJob job, UUID ownerId, Optional<UUID> ownerTeamId, UUID firstStageId) {
        Project project = new Project();
        project.customerId = customerId;
        project.stageId = firstStageId;
        project.assignOwner(ownerId, ownerTeamId);
        project.writeJob(job);
        return project;
    }

    void change(ProjectJob job) {
        writeJob(job);
    }

    /**
     * A move to any other status (docs/domain-model.md, "Projects"). Completed sets completedAt; moving
     * away from it clears it.
     */
    void moveTo(List<LinkedProjectStage> stages, UUID targetId, Instant now) {
        LinkedProjectStage target = stages.stream()
                .filter(stage -> stage.id().equals(targetId))
                .findFirst()
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not a project status of the tenant"));
        if (target.id().equals(stageId)) {
            throw new CrmException(ErrorCode.CONFLICT, "The project is already at this status");
        }
        stageId = target.id();
        completedAt = target.completed() ? now : null;
    }

    /** A new owner with their team, at any status: a completed project can still have unpaid invoices. */
    void handOver(UUID newOwner, Optional<UUID> newTeam) {
        if (getOwnerId().equals(Optional.of(newOwner))) {
            throw new CrmException(ErrorCode.CONFLICT, "The project already belongs to this member");
        }
        assignOwner(newOwner, newTeam);
    }

    private void writeJob(ProjectJob job) {
        name = job.name();
        enquiryTypeId = job.enquiryTypeId().orElse(null);
        description = job.description().orElse(null);
        siteAddress = job.siteAddress().orElse(null);
        amount = job.amount().orElse(null);
        startDate = job.startDate().orElse(null);
        dueDate = job.dueDate().orElse(null);
    }

    Optional<Instant> getCompletedAt() {
        return Optional.ofNullable(completedAt);
    }

    UUID getStageId() {
        return stageId;
    }

    Optional<UUID> getEnquiryTypeId() {
        return Optional.ofNullable(enquiryTypeId);
    }

    UUID getCustomerId() {
        return customerId;
    }

    String getName() {
        return name;
    }
}
