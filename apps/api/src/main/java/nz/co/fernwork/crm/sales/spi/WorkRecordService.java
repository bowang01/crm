package nz.co.fernwork.crm.sales.spi;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.sales.lead.LeadWorkService;
import nz.co.fernwork.crm.sales.project.ProjectWorkService;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.MemberAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the activities module needs to know about the records its rows belong to. A row belongs to one
 * customer, and optionally to one of its leads or projects; it follows the lead or project, and the
 * customer only when it has neither (docs/domain-model.md, "Activities, tasks and meetings").
 */
@Service
public class WorkRecordService {

    private final CustomerService customerService;
    private final LeadWorkService leadWorkService;
    private final ProjectWorkService projectWorkService;

    WorkRecordService(
            CustomerService customerService, LeadWorkService leadWorkService, ProjectWorkService projectWorkService) {
        this.customerService = customerService;
        this.leadWorkService = leadWorkService;
        this.projectWorkService = projectWorkService;
    }

    /** The record a row is added to or listed for: exactly one of a customer, a lead and a project. */
    public record Subject(Optional<UUID> customerId, Optional<UUID> leadId, Optional<UUID> projectId) {

        /** VALIDATION_FAILED unless exactly one is given. */
        public Subject {
            int given =
                    (customerId.isPresent() ? 1 : 0) + (leadId.isPresent() ? 1 : 0) + (projectId.isPresent() ? 1 : 0);
            if (given != 1) {
                throw new CrmException(
                        ErrorCode.VALIDATION_FAILED, "Give exactly one of customerId, leadId and projectId");
            }
        }
    }

    /**
     * The record behind a subject: its customer, the lead or project when it is one, its name, and the owner
     * and team that decide who may open it (no owner: everybody).
     */
    public record WorkRecord(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            String name,
            Optional<UUID> ownerId,
            Optional<UUID> teamId) {

        /** Whether a colleague passes the access scope for this record. */
        public boolean openableBy(MemberAccess access) {
            return access.mayOpen(ownerId, teamId);
        }
    }

    /** The record when the member may open it; NOT_FOUND otherwise. Read only. */
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkRecord open(Subject subject) {
        return find(subject).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /**
     * Locks the record for a new row, in the lock order of docs/architecture.md: the customer, then the lead
     * or project. NOT_FOUND when the member may not open it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkRecord lock(Subject subject) {
        if (subject.leadId().isPresent()) {
            LeadWorkService.WorkLead lead =
                    leadWorkService.lock(subject.leadId().get());
            return lead(lead);
        }
        if (subject.projectId().isPresent()) {
            return project(projectWorkService.lock(subject.projectId().get()));
        }
        // Checked within the member's scope first, so probing ids does not take locks on colleagues' customers
        open(subject);
        if (!customerService.lockForLeadChange(subject.customerId().get())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return open(subject);
    }

    /**
     * The records a row follows that the member may open: its lead and its project, or its customer when it
     * has neither. Empty when the member may open none of them.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<WorkRecord> openRecords(UUID customerId, Optional<UUID> leadId, Optional<UUID> projectId) {
        List<WorkRecord> records = new ArrayList<>();
        leadId.flatMap(leadWorkService::find).map(WorkRecordService::lead).ifPresent(records::add);
        projectId
                .flatMap(projectWorkService::find)
                .map(WorkRecordService::project)
                .ifPresent(records::add);
        if (leadId.isEmpty() && projectId.isEmpty()) {
            find(new Subject(Optional.of(customerId), Optional.empty(), Optional.empty()))
                    .ifPresent(records::add);
        }
        return records;
    }

    /** Whether the member may see a row; see {@link #openRecords}. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean mayOpen(UUID customerId, Optional<UUID> leadId, Optional<UUID> projectId) {
        return !openRecords(customerId, leadId, projectId).isEmpty();
    }

    /** The names of customers, also those the member may not open; deleted customers are missing. */
    @Transactional(readOnly = true)
    public Map<UUID, String> customerNames(Collection<UUID> customerIds) {
        return customerService.namesOf(customerIds);
    }

    private Optional<WorkRecord> find(Subject subject) {
        if (subject.leadId().isPresent()) {
            return leadWorkService.find(subject.leadId().get()).map(WorkRecordService::lead);
        }
        if (subject.projectId().isPresent()) {
            return projectWorkService.find(subject.projectId().get()).map(WorkRecordService::project);
        }
        UUID customerId = subject.customerId().get();
        return customerService
                .ownerOf(customerId)
                .map(owner -> new WorkRecord(
                        customerId, Optional.empty(), Optional.empty(), owner.name(), owner.ownerId(), owner.teamId()));
    }

    private static WorkRecord lead(LeadWorkService.WorkLead lead) {
        return new WorkRecord(
                lead.customerId(),
                Optional.of(lead.id()),
                Optional.empty(),
                lead.name(),
                lead.ownerId(),
                lead.teamId());
    }

    private static WorkRecord project(ProjectWorkService.WorkProject project) {
        return new WorkRecord(
                project.customerId(),
                Optional.empty(),
                Optional.of(project.id()),
                project.name(),
                project.ownerId(),
                project.teamId());
    }
}
