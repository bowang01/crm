package nz.co.fernwork.crm.activities.meeting;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.activities.activity.ActivityService;
import nz.co.fernwork.crm.activities.activity.ActivityType;
import nz.co.fernwork.crm.activities.meeting.Meeting.Details;
import nz.co.fernwork.crm.activities.meeting.dto.CreateMeetingRequest;
import nz.co.fernwork.crm.activities.meeting.dto.MeetingResponse;
import nz.co.fernwork.crm.activities.meeting.dto.MeetingResponse.MeetingPersonResponse;
import nz.co.fernwork.crm.activities.meeting.dto.MeetingResponse.MeetingRecordResponse;
import nz.co.fernwork.crm.activities.meeting.dto.SaveMeetingResultRequest;
import nz.co.fernwork.crm.activities.meeting.dto.UpdateMeetingRequest;
import nz.co.fernwork.crm.activities.spi.MeetingCalendarListener;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Plans, lists and changes meetings. Whoever may open a record sees its meetings; only whoever holds a
 * meeting, whoever added it, or an admin changes, deletes it or saves its result. Saving the result writes
 * an activity on the same record and marks the meeting done. Adding takes the locks of docs/architecture.md,
 * "Records of one customer".
 */
@Service
public class MeetingService {

    private final MeetingRepository meetingRepository;
    private final MeetingQueries meetingQueries;
    private final WorkRecordService workRecordService;
    private final ActivityService activityService;
    private final CurrentUser currentUser;
    private final List<MeetingCalendarListener> calendarListeners;
    private final Clock clock;

    MeetingService(
            MeetingRepository meetingRepository,
            MeetingQueries meetingQueries,
            WorkRecordService workRecordService,
            ActivityService activityService,
            CurrentUser currentUser,
            List<MeetingCalendarListener> calendarListeners,
            Clock clock) {
        this.meetingRepository = meetingRepository;
        this.meetingQueries = meetingQueries;
        this.workRecordService = workRecordService;
        this.activityService = activityService;
        this.currentUser = currentUser;
        this.calendarListeners = List.copyOf(calendarListeners);
        this.clock = clock;
    }

    /** The meeting waits for its owner's calendar: the calendar module starts the write after the commit. */
    private void calendarWaits(Meeting meeting, CurrentMember member) {
        if (meeting.getCalendarSyncState() == CalendarSyncState.PENDING) {
            calendarListeners.forEach(listener -> listener.meetingWaitsForCalendar(member.tenantId()));
        }
    }

    /** The meetings of one record the member may open, or (with no record) those the member holds. */
    @Transactional(readOnly = true)
    public PageResponse<MeetingResponse> list(
            Optional<UUID> customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<MeetingState> state,
            Optional<Instant> from,
            Optional<Instant> to,
            PageParams page) {
        CurrentMember member = currentUser.requireMember();
        boolean ofRecord = customerId.isPresent() || leadId.isPresent() || projectId.isPresent();
        if (ofRecord) {
            workRecordService.open(new Subject(customerId, leadId, projectId));
        }
        if (from.isPresent() && to.isPresent() && !to.get().isAfter(from.get())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "to must be after from");
        }
        MeetingFilter filter = new MeetingFilter(
                customerId,
                leadId,
                projectId,
                ofRecord ? Optional.empty() : Optional.of(member.userId()),
                state,
                from,
                to);
        PageResponse<MeetingRow> rows = meetingQueries.list(filter, page);
        return new PageResponse<>(responses(rows.items(), member), rows.page(), rows.pageSize(), rows.total());
    }

    @Transactional
    public MeetingResponse create(CreateMeetingRequest request) {
        CurrentMember member = currentUser.requireMember();
        Subject subject =
                new Subject(orEmpty(request.customerId()), orEmpty(request.leadId()), orEmpty(request.projectId()));
        WorkRecord record = workRecordService.lock(subject);
        Meeting meeting = meetingRepository.save(Meeting.plan(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                details(
                        request.type(),
                        request.title(),
                        request.startsAt(),
                        request.durationMinutes(),
                        request.place(),
                        request.attendees(),
                        request.note()),
                member.userId(),
                member.teamId()));
        meetingRepository.flush();
        calendarWaits(meeting, member);
        return get(meeting.getId());
    }

    @Transactional
    public MeetingResponse update(UUID id, UpdateMeetingRequest request) {
        CurrentMember member = currentUser.requireMember();
        Meeting meeting = findEditable(id, member);
        meeting.checkVersion(request.version());
        meeting.edit(details(
                request.type(),
                request.title(),
                request.startsAt(),
                request.durationMinutes(),
                request.place(),
                request.attendees(),
                request.note()));
        meetingRepository.flush();
        calendarWaits(meeting, member);
        return get(id);
    }

    /** Saves what came out of the meeting as an activity and marks the meeting done. */
    @Transactional
    public MeetingResponse saveResult(UUID id, SaveMeetingResultRequest request) {
        CurrentMember member = currentUser.requireMember();
        Meeting found = findEditable(id, member);
        // The record first, then the meeting (docs/architecture.md, "Records of one customer")
        workRecordService.lock(new Subject(
                found.getLeadId().isEmpty() && found.getProjectId().isEmpty()
                        ? Optional.of(found.getCustomerId())
                        : Optional.empty(),
                found.getLeadId(),
                found.getLeadId().isEmpty() ? found.getProjectId() : Optional.empty()));
        // Locked, so two results cannot be saved for one meeting
        Meeting meeting =
                meetingRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        meeting.checkVersion(request.version());
        meeting.markDone(clock.instant());
        activityService.recordMeetingResult(
                meeting.getCustomerId(),
                meeting.getLeadId(),
                meeting.getProjectId(),
                meeting.getId(),
                activityType(meeting.getType()),
                request.content(),
                meeting.getStartsAt());
        meetingRepository.flush();
        return get(id);
    }

    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireMember();
        Meeting meeting = findEditable(id, member);
        meeting.delete(clock.instant());
        meetingRepository.flush();
        calendarWaits(meeting, member);
    }

    /** The member's "try again" for a meeting that is not in Outlook. */
    @Transactional
    public MeetingResponse retryCalendarSync(UUID id) {
        CurrentMember member = currentUser.requireMember();
        Meeting meeting = findEditable(id, member);
        if (meeting.getCalendarSyncState() == CalendarSyncState.FAILED) {
            meeting.requestCalendarSync();
            meetingRepository.flush();
            calendarWaits(meeting, member);
        }
        return get(id);
    }

    private MeetingResponse get(UUID id) {
        CurrentMember member = currentUser.requireMember();
        MeetingRow row = meetingQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return responses(List.of(row), member).get(0);
    }

    /** NOT_FOUND unless the member holds the meeting, added it, or is an admin. */
    private Meeting findEditable(UUID id, CurrentMember member) {
        Meeting meeting = meetingRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!mayEdit(meeting.getOwnerId(), meeting.getCreatedById(), member)
                || !workRecordService.mayOpen(meeting.getCustomerId(), meeting.getLeadId(), meeting.getProjectId())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return meeting;
    }

    private static boolean mayEdit(UUID ownerId, Optional<UUID> createdById, CurrentMember member) {
        return member.admin()
                || ownerId.equals(member.userId())
                || createdById.filter(member.userId()::equals).isPresent();
    }

    private static ActivityType activityType(MeetingType type) {
        return switch (type) {
            case SITE -> ActivityType.VISIT;
            case PHONE -> ActivityType.CALL;
            case TEAMS, MEET -> ActivityType.NOTE;
        };
    }

    private static Details details(
            MeetingType type,
            String title,
            java.time.Instant startsAt,
            int durationMinutes,
            Optional<String> place,
            Optional<List<String>> attendees,
            Optional<String> note) {
        return new Details(
                type,
                title.strip(),
                startsAt,
                durationMinutes,
                clean(place),
                orEmpty(attendees).orElse(List.of()).stream()
                        .map(String::strip)
                        .distinct()
                        .toList(),
                clean(note));
    }

    private List<MeetingResponse> responses(List<MeetingRow> rows, CurrentMember member) {
        Set<UUID> customerIds = rows.stream().map(MeetingRow::customerId).collect(Collectors.toSet());
        Map<UUID, String> customerNames = workRecordService.customerNames(customerIds);
        return rows.stream()
                .map(row -> new MeetingResponse(
                        row.id(),
                        row.type(),
                        row.title(),
                        row.startsAt(),
                        row.durationMinutes(),
                        Optional.ofNullable(row.place()),
                        row.attendees(),
                        Optional.ofNullable(row.note()),
                        row.doneAt() == null ? MeetingState.PLANNED : MeetingState.DONE,
                        Optional.ofNullable(row.doneAt()),
                        row.customerId(),
                        Optional.ofNullable(customerNames.get(row.customerId())),
                        Optional.ofNullable(row.leadId())
                                .map(id -> new MeetingRecordResponse(id, Optional.ofNullable(row.leadName()))),
                        Optional.ofNullable(row.projectId())
                                .map(id -> new MeetingRecordResponse(id, Optional.ofNullable(row.projectName()))),
                        Optional.ofNullable(row.ownerName())
                                .map(name -> new MeetingPersonResponse(row.ownerId(), name)),
                        mayEdit(row.ownerId(), Optional.ofNullable(row.createdById()), member),
                        row.createdAt(),
                        Optional.ofNullable(row.joinUrl()),
                        row.calendarSyncState(),
                        Optional.ofNullable(row.calendarError()),
                        row.version()))
                .toList();
    }

    private static Optional<String> clean(Optional<String> value) {
        return orEmpty(value).map(String::strip).filter(text -> !text.isEmpty());
    }

    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }
}
