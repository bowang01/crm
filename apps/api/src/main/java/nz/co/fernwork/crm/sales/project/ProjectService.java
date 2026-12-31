package nz.co.fernwork.crm.sales.project;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.sales.customer.CustomerService;
import nz.co.fernwork.crm.sales.customer.CustomerService.ProjectCustomer;
import nz.co.fernwork.crm.sales.project.ProjectQueries.BoardColumn;
import nz.co.fernwork.crm.sales.project.dto.ChangeProjectStageRequest;
import nz.co.fernwork.crm.sales.project.dto.CreateProjectRequest;
import nz.co.fernwork.crm.sales.project.dto.HandOverProjectRequest;
import nz.co.fernwork.crm.sales.project.dto.ProjectBoardResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectBoardResponse.ProjectBoardColumnResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectListItemResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse;
import nz.co.fernwork.crm.sales.project.dto.ProjectResponse.ProjectCustomerResponse;
import nz.co.fernwork.crm.sales.project.dto.UpdateProjectRequest;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.sales.spi.ProjectCompletedListener;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedProjectStage;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.HandOverScope;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.SortDirection;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.ActiveMember;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Projects of the current tenant, within the member's access scope: the project of a won lead, projects on
 * their own, and the list, board, details and status changes. Locks follow docs/architecture.md: the
 * customer, then the project, then the owner's membership, then the settings rows.
 */
@Service
public class ProjectService {

    /** How far back the Completed column of the board goes. */
    static final Duration COMPLETED_ON_BOARD = Duration.ofDays(30);

    private final ProjectRepository projectRepository;
    private final ProjectQueries projectQueries;
    private final CustomerService customerService;
    private final SettingsLinkService settingsLinkService;
    private final MemberLookupService memberLookupService;
    private final List<ProjectCompletedListener> projectCompletedListeners;
    private final List<HandOverListener> handOverListeners;
    private final CurrentUser currentUser;
    private final Clock clock;

    ProjectService(
            ProjectRepository projectRepository,
            ProjectQueries projectQueries,
            CustomerService customerService,
            SettingsLinkService settingsLinkService,
            MemberLookupService memberLookupService,
            List<ProjectCompletedListener> projectCompletedListeners,
            List<HandOverListener> handOverListeners,
            CurrentUser currentUser,
            Clock clock) {
        this.projectRepository = projectRepository;
        this.projectQueries = projectQueries;
        this.customerService = customerService;
        this.settingsLinkService = settingsLinkService;
        this.memberLookupService = memberLookupService;
        this.projectCompletedListeners = projectCompletedListeners;
        this.handOverListeners = handOverListeners;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Writes the project of a lead being won, in the winning transaction. The caller has locked the customer,
     * the lead and the owner's membership; the project statuses and the enquiry type are locked for share
     * here, so neither is deleted meanwhile (docs/architecture.md, "Settings rows in use").
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createForWonLead(WonLead lead) {
        UUID firstStage = settingsLinkService.lockFirstProjectStage();
        lead.enquiryTypeId().ifPresent(settingsLinkService::lockEnquiryType);
        Project project = projectRepository.save(Project.fromWonLead(lead, firstStage));
        projectRepository.flush();
        return project.getId();
    }

    /** The project of a lead, when the member may open it. */
    @Transactional(readOnly = true)
    public Optional<ProjectLink> findForLead(UUID leadId) {
        return projectRepository
                .findByLeadId(leadId)
                .map(project -> new ProjectLink(project.getId(), project.getName()));
    }

    public record ProjectLink(UUID id, String name) {}

    @Transactional(readOnly = true)
    public PageResponse<ProjectListItemResponse> list(
            ProjectListFilter filter, ProjectSort sort, SortDirection direction, PageParams page) {
        currentUser.requireMember();
        PageResponse<ProjectRow> rows = projectQueries.list(withCustomerNames(filter), sort, direction, page);
        Map<UUID, String> names = customerNames(rows.items());
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> ProjectResponses.item(row, names))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional(readOnly = true)
    public ProjectBoardResponse board(ProjectListFilter filter) {
        currentUser.requireMember();
        Instant since = clock.instant().minus(COMPLETED_ON_BOARD);
        List<BoardColumn> columns = projectQueries.board(withCustomerNames(filter), since);
        Map<UUID, String> names = customerNames(
                columns.stream().flatMap(column -> column.rows().stream()).toList());
        return new ProjectBoardResponse(
                since,
                ProjectQueries.CARDS_PER_COLUMN,
                columns.stream()
                        .map(column -> new ProjectBoardColumnResponse(
                                ProjectResponses.stage(column.stage()),
                                column.count(),
                                column.total(),
                                column.rows().stream()
                                        .map(row -> ProjectResponses.item(row, names))
                                        .toList()))
                        .toList());
    }

    @Transactional(readOnly = true)
    public ProjectResponse get(UUID id) {
        currentUser.requireMember();
        return response(projectQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)));
    }

    /**
     * A project on its own, at the first status, for the owner of the customer (for an Enquiry only
     * customer, the chosen owner, who becomes the customer's first owner). Locks: the customer, the owner's
     * membership, then the statuses and the enquiry type.
     */
    @Transactional
    public ProjectResponse create(CreateProjectRequest request) {
        currentUser.requireMember();
        ProjectCustomer customer =
                customerService.customerForNewProject(request.customerId(), optional(request.ownerId()));
        UUID firstStage = settingsLinkService.lockFirstProjectStage();
        ProjectJob job = job(
                request.name(),
                request.enquiryTypeId(),
                request.description(),
                request.siteAddress(),
                request.amount(),
                request.startDate(),
                request.dueDate());
        job.enquiryTypeId().ifPresent(this::lockShownEnquiryType);
        Project project =
                Project.create(customer.customerId(), job, customer.ownerId(), customer.ownerTeamId(), firstStage);
        projectRepository.save(project);
        projectRepository.flush();
        // The owner of the customer may be a colleague whose records the member cannot open
        return response(projectQueries.findAfterOwnerChange(project.getId()));
    }

    /** The details of a project. A hidden enquiry type may stay, but cannot be chosen anew. */
    @Transactional
    public ProjectResponse update(UUID id, UpdateProjectRequest request) {
        currentUser.requireMember();
        Project project =
                projectRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        project.checkVersion(request.version());
        ProjectJob job = job(
                request.name(),
                request.enquiryTypeId(),
                request.description(),
                request.siteAddress(),
                request.amount(),
                request.startDate(),
                request.dueDate());
        job.enquiryTypeId().ifPresent(enquiryTypeId -> {
            Optional<Boolean> shown = settingsLinkService.lockEnquiryType(enquiryTypeId);
            boolean kept = project.getEnquiryTypeId().equals(Optional.of(enquiryTypeId));
            if (shown.isEmpty() || (!shown.get() && !kept)) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a shown enquiry type of the tenant");
            }
        });
        project.change(job);
        projectRepository.flush();
        return get(id);
    }

    /**
     * A move to any status. Locks the customer first, because a project that is completed or not decides
     * whether the customer can be deleted (docs/architecture.md, "Records of one customer").
     */
    @Transactional
    public ProjectResponse changeStage(UUID id, ChangeProjectStageRequest request) {
        currentUser.requireMember();
        UUID customerId = projectRepository.findCustomerId(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        // A project always has its customer: deleting the customer deletes its completed projects with it
        if (!customerService.lockForLeadChange(customerId)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        Project project =
                projectRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        project.checkVersion(request.version());
        List<LinkedProjectStage> stages = settingsLinkService.lockProjectStages();
        project.moveTo(stages, request.stageId(), clock.instant());
        projectRepository.flush();
        if (project.getCompletedAt().isPresent()) {
            project.getOwnerId()
                    .ifPresent(ownerId ->
                            projectCompletedListeners.forEach(listener -> listener.projectCompleted(id, ownerId)));
        }
        return get(id);
    }

    /**
     * Gives a project to another member within the role's "hand over to" reach; owner and team move together.
     * Locks: the customer (the note on the project refers to it), the project, then the new owner's membership
     * (docs/architecture.md).
     */
    @Transactional
    public ProjectResponse handOver(UUID id, HandOverProjectRequest request) {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin() && member.handOverScope() == HandOverScope.NONE) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        UUID customerId = projectRepository.findCustomerId(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!customerService.lockForLeadChange(customerId)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        Project project =
                projectRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        project.checkVersion(request.version());
        ActiveMember owner = memberLookupService
                .lockActiveMember(request.toUserId())
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not an active member"));
        if (!member.mayHandOverTo(owner.userId(), owner.teamId())) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        Optional<UUID> oldOwnerId = project.getOwnerId();
        project.handOver(owner.userId(), owner.teamId());
        projectRepository.flush();
        Optional<String> note = clean(request.note());
        handOverListeners.forEach(listener -> listener.handedOver(
                project.getCustomerId(),
                Optional.empty(),
                Optional.of(id),
                oldOwnerId,
                owner.userId(),
                owner.teamId(),
                note,
                true));
        // The new owner may be outside the scope of the member who handed it over
        return response(projectQueries.findAfterOwnerChange(id));
    }

    /** The search text also matches the name of the customer, also one the member may not open. */
    private ProjectListFilter withCustomerNames(ProjectListFilter filter) {
        List<UUID> ids = filter.q()
                .map(String::strip)
                .filter(text -> !text.isEmpty())
                .map(customerService::idsByName)
                .orElse(List.of());
        return new ProjectListFilter(
                filter.q(),
                filter.stageId(),
                filter.state(),
                filter.ownerId(),
                filter.customerId(),
                filter.completedFrom(),
                ids);
    }

    private ProjectResponse response(ProjectRow row) {
        Optional<ProjectCustomerResponse> customer = customerService
                .linkOfLead(row.customerId())
                .map(link -> new ProjectCustomerResponse(link.id(), link.name(), link.mayOpen()));
        return ProjectResponses.detail(row, customer);
    }

    private Map<UUID, String> customerNames(Collection<ProjectRow> rows) {
        Set<UUID> ids = rows.stream().map(ProjectRow::customerId).collect(Collectors.toSet());
        return customerService.namesOf(ids);
    }

    private void lockShownEnquiryType(UUID id) {
        if (!settingsLinkService.lockEnquiryType(id).orElse(false)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a shown enquiry type of the tenant");
        }
    }

    private static ProjectJob job(
            String name,
            Optional<UUID> enquiryTypeId,
            Optional<String> description,
            Optional<String> siteAddress,
            Optional<BigDecimal> amount,
            Optional<LocalDate> startDate,
            Optional<LocalDate> dueDate) {
        Optional<LocalDate> start = optional(startDate);
        Optional<LocalDate> due = optional(dueDate);
        if (start.isPresent() && due.isPresent() && due.get().isBefore(start.get())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The due date is before the start date");
        }
        return new ProjectJob(
                name.strip(),
                optional(enquiryTypeId),
                clean(description),
                clean(siteAddress),
                optional(amount),
                start,
                due);
    }

    private static <T> Optional<T> optional(Optional<T> value) {
        return Objects.requireNonNullElse(value, Optional.empty());
    }

    /** Stripped; blank or left out is empty. */
    private static Optional<String> clean(Optional<String> value) {
        return optional(value).map(String::strip).filter(text -> !text.isEmpty());
    }
}
