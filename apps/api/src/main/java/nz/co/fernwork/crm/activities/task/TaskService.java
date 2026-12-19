package nz.co.fernwork.crm.activities.task;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.activities.task.Task.Details;
import nz.co.fernwork.crm.activities.task.dto.ChangeTaskStatusRequest;
import nz.co.fernwork.crm.activities.task.dto.CreateTaskRequest;
import nz.co.fernwork.crm.activities.task.dto.TaskResponse;
import nz.co.fernwork.crm.activities.task.dto.TaskResponse.TaskPersonResponse;
import nz.co.fernwork.crm.activities.task.dto.TaskResponse.TaskRecordResponse;
import nz.co.fernwork.crm.activities.task.dto.UpdateTaskRequest;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.ActiveMember;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adds, lists and changes tasks. Whoever may open a record sees its tasks and can mark them done; only the
 * assignee, whoever added the task, or an admin changes, reassigns or deletes it, and My tasks shows what
 * is assigned to the member. Adding takes the locks of docs/architecture.md, "Records of one customer".
 */
@Service
public class TaskService {

    private final TaskRepository taskRepository;
    private final TaskQueries taskQueries;
    private final WorkRecordService workRecordService;
    private final MemberLookupService memberLookupService;
    private final TenantProfileService tenantProfileService;
    private final CurrentUser currentUser;
    private final Clock clock;

    TaskService(
            TaskRepository taskRepository,
            TaskQueries taskQueries,
            WorkRecordService workRecordService,
            MemberLookupService memberLookupService,
            TenantProfileService tenantProfileService,
            CurrentUser currentUser,
            Clock clock) {
        this.taskRepository = taskRepository;
        this.taskQueries = taskQueries;
        this.workRecordService = workRecordService;
        this.memberLookupService = memberLookupService;
        this.tenantProfileService = tenantProfileService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The tasks of one record the member may open, or (with no record) those assigned to the member. */
    @Transactional(readOnly = true)
    public PageResponse<TaskResponse> list(
            Optional<UUID> customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<TaskStatus> status,
            PageParams page) {
        CurrentMember member = currentUser.requireMember();
        boolean ofRecord = customerId.isPresent() || leadId.isPresent() || projectId.isPresent();
        if (ofRecord) {
            workRecordService.open(new Subject(customerId, leadId, projectId));
        }
        TaskFilter filter = new TaskFilter(
                customerId, leadId, projectId, ofRecord ? Optional.empty() : Optional.of(member.userId()), status);
        PageResponse<TaskRow> rows = taskQueries.list(filter, page);
        List<TaskResponse> items = responses(rows.items(), member);
        return new PageResponse<>(items, rows.page(), rows.pageSize(), rows.total());
    }

    @Transactional
    public TaskResponse create(CreateTaskRequest request) {
        CurrentMember member = currentUser.requireMember();
        Subject subject =
                new Subject(orEmpty(request.customerId()), orEmpty(request.leadId()), orEmpty(request.projectId()));
        WorkRecord record = workRecordService.lock(subject);
        ActiveMember assignee =
                lockAssignee(member, orEmpty(request.assigneeId()).orElse(member.userId()));
        checkAssigneeMayOpen(assignee.userId(), List.of(record));
        ZoneId zone = zone();
        Task task = taskRepository.save(Task.add(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                details(request.title(), request.description(), request.dueDate(), request.remindAt(), zone),
                assignee.userId(),
                assignee.teamId()));
        taskRepository.flush();
        return get(task.getId());
    }

    @Transactional
    public TaskResponse update(UUID id, UpdateTaskRequest request) {
        CurrentMember member = currentUser.requireMember();
        Task task = findEditable(id, member);
        task.checkVersion(request.version());
        task.edit(details(request.title(), request.description(), request.dueDate(), request.remindAt(), zone()));
        if (!task.getOwnerId().equals(request.assigneeId())) {
            // The record is locked before the assignee, like when a task is added; the member must open it
            WorkRecord record = workRecordService.lock(new Subject(
                    task.getLeadId().isEmpty() && task.getProjectId().isEmpty()
                            ? Optional.of(task.getCustomerId())
                            : Optional.empty(),
                    task.getLeadId(),
                    task.getLeadId().isEmpty() ? task.getProjectId() : Optional.empty()));
            ActiveMember assignee = lockAssignee(member, request.assigneeId());
            checkAssigneeMayOpen(assignee.userId(), List.of(record));
            task.assign(assignee.userId(), assignee.teamId());
        }
        taskRepository.flush();
        return get(id);
    }

    /** Marks the task done or open again; anybody who may open its record can. */
    @Transactional
    public TaskResponse changeStatus(UUID id, ChangeTaskStatusRequest request) {
        CurrentMember member = currentUser.requireMember();
        Task task = taskRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!mayEdit(task, member)
                && !workRecordService.mayOpen(task.getCustomerId(), task.getLeadId(), task.getProjectId())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        task.checkVersion(request.version());
        if (request.status() == TaskStatus.DONE) {
            task.complete(clock.instant());
        } else {
            task.reopen();
        }
        taskRepository.flush();
        return get(id);
    }

    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireMember();
        findEditable(id, member).delete(clock.instant());
        taskRepository.flush();
    }

    private TaskResponse get(UUID id) {
        CurrentMember member = currentUser.requireMember();
        TaskRow row = taskQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return responses(List.of(row), member).get(0);
    }

    /** NOT_FOUND unless the member is the assignee or creator of the task, or an admin. */
    private Task findEditable(UUID id, CurrentMember member) {
        Task task = taskRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!mayEdit(task, member)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        // Whoever lost the record no longer changes its tasks, except a task assigned to them
        if (!task.getOwnerId().equals(member.userId())
                && !workRecordService.mayOpen(task.getCustomerId(), task.getLeadId(), task.getProjectId())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return task;
    }

    private static boolean mayEdit(Task task, CurrentMember member) {
        return member.admin()
                || task.getOwnerId().equals(member.userId())
                || task.getCreatedById().filter(member.userId()::equals).isPresent();
    }

    /** The assignee must be able to open the record, or they could not read their own task. */
    private void checkAssigneeMayOpen(UUID assigneeId, List<WorkRecord> records) {
        boolean mayOpen = memberLookupService
                .findActiveAccess(assigneeId)
                .filter(access -> records.stream().anyMatch(record -> record.openableBy(access)))
                .isPresent();
        if (!mayOpen) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The assignee cannot open the record");
        }
    }

    /** An active member within the role's "create for" reach, with their membership locked for share. */
    private ActiveMember lockAssignee(CurrentMember member, UUID assigneeId) {
        ActiveMember assignee = memberLookupService
                .lockActiveMember(assigneeId)
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not an active member"));
        if (!member.mayCreateFor(assignee.userId(), assignee.teamId())) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return assignee;
    }

    /** The due day ends at the last second of the day in the tenant's time zone. */
    private static Details details(
            String title,
            Optional<String> description,
            Optional<LocalDate> dueDate,
            Optional<Instant> remindAt,
            ZoneId zone) {
        return new Details(
                title.strip(),
                orEmpty(description).map(String::strip).filter(text -> !text.isEmpty()),
                orEmpty(dueDate)
                        .map(date ->
                                date.plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(1)),
                orEmpty(remindAt));
    }

    private ZoneId zone() {
        return ZoneId.of(tenantProfileService.current().timeZone());
    }

    private List<TaskResponse> responses(List<TaskRow> rows, CurrentMember member) {
        ZoneId zone = zone();
        Instant now = clock.instant();
        Set<UUID> customerIds = rows.stream().map(TaskRow::customerId).collect(Collectors.toSet());
        Map<UUID, String> customerNames = workRecordService.customerNames(customerIds);
        return rows.stream()
                .map(row -> {
                    Optional<Instant> dueAt = Optional.ofNullable(row.dueAt());
                    boolean mine = row.ownerId().equals(member.userId())
                            || row.createdById() != null && row.createdById().equals(member.userId());
                    return new TaskResponse(
                            row.id(),
                            row.title(),
                            Optional.ofNullable(row.description()),
                            dueAt.map(due -> due.atZone(zone).toLocalDate()),
                            Optional.ofNullable(row.remindAt()),
                            row.status(),
                            Optional.ofNullable(row.completedAt()),
                            row.status() == TaskStatus.OPEN
                                    ? Optional.of(TaskGroup.of(dueAt, now, zone))
                                    : Optional.empty(),
                            row.customerId(),
                            Optional.ofNullable(customerNames.get(row.customerId())),
                            Optional.ofNullable(row.leadId())
                                    .map(id -> new TaskRecordResponse(id, Optional.ofNullable(row.leadName()))),
                            Optional.ofNullable(row.projectId())
                                    .map(id -> new TaskRecordResponse(id, Optional.ofNullable(row.projectName()))),
                            Optional.ofNullable(row.ownerName())
                                    .map(name -> new TaskPersonResponse(row.ownerId(), name)),
                            member.admin() || mine,
                            row.createdAt(),
                            row.version());
                })
                .toList();
    }

    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }
}
