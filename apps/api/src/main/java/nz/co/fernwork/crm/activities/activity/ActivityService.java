package nz.co.fernwork.crm.activities.activity;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.activities.activity.dto.ActivityResponse;
import nz.co.fernwork.crm.activities.activity.dto.ActivityResponse.ActivityWriterResponse;
import nz.co.fernwork.crm.activities.activity.dto.CreateActivityRequest;
import nz.co.fernwork.crm.activities.activity.dto.MentionableResponse;
import nz.co.fernwork.crm.activities.activity.dto.UpdateActivityRequest;
import nz.co.fernwork.crm.activities.notification.NotificationEntityType;
import nz.co.fernwork.crm.activities.notification.NotificationService;
import nz.co.fernwork.crm.activities.notification.NotificationType;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logs activities on a customer, lead or project and lists them for whoever may open that record. Only
 * whoever wrote an activity, or an admin, changes or deletes it. Adding takes the locks of
 * docs/architecture.md, "Records of one customer".
 */
@Service
public class ActivityService {

    private final ActivityRepository activityRepository;
    private final ActivityQueries activityQueries;
    private final WorkRecordService workRecordService;
    private final MemberLookupService memberLookupService;
    private final NotificationService notificationService;
    private final CurrentUser currentUser;
    private final Clock clock;

    private static final int MENTION_SEARCH_LIMIT = 500;

    ActivityService(
            ActivityRepository activityRepository,
            ActivityQueries activityQueries,
            WorkRecordService workRecordService,
            MemberLookupService memberLookupService,
            NotificationService notificationService,
            CurrentUser currentUser,
            Clock clock) {
        this.activityRepository = activityRepository;
        this.activityQueries = activityQueries;
        this.workRecordService = workRecordService;
        this.memberLookupService = memberLookupService;
        this.notificationService = notificationService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The activities of one record the member may open, newest first. */
    @Transactional(readOnly = true)
    public PageResponse<ActivityResponse> list(Subject subject, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        workRecordService.open(subject);
        PageResponse<ActivityRow> rows = subject.leadId().isPresent()
                ? activityQueries.listForLead(subject.leadId().get(), page)
                : subject.projectId().isPresent()
                        ? activityQueries.listForProject(subject.projectId().get(), page)
                        : activityQueries.listForCustomer(subject.customerId().get(), page);
        return new PageResponse<>(
                rows.items().stream().map(row -> response(row, member)).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional
    public ActivityResponse create(CreateActivityRequest request) {
        CurrentMember member = currentUser.requireMember();
        Subject subject =
                new Subject(orEmpty(request.customerId()), orEmpty(request.leadId()), orEmpty(request.projectId()));
        WorkRecord record = workRecordService.lock(subject);
        Instant now = clock.instant();
        Activity activity = activityRepository.save(Activity.record(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                request.type(),
                request.content().strip(),
                orEmpty(request.occurredAt()).orElse(now),
                Optional.empty(),
                now,
                member.userId(),
                member.teamId()));
        activityRepository.flush();
        mention(request, record, member);
        return get(activity.getId());
    }

    /**
     * The colleagues who may open a record, to tell about a note on it: not the member, sorted by name, those
     * whose name contains q. Looks at the first 500 active members.
     */
    @Transactional(readOnly = true)
    public PageResponse<MentionableResponse> mentionable(Subject subject, Optional<String> q, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        WorkRecord record = workRecordService.open(subject);
        List<MentionableResponse> all = memberLookupService.listActiveAccess(q, MENTION_SEARCH_LIMIT).stream()
                .filter(access -> !access.userId().equals(member.userId()) && record.openableBy(access))
                .map(access -> new MentionableResponse(access.userId(), access.name()))
                .toList();
        int from = Math.min(page.offset(), all.size());
        int to = Math.min(from + page.pageSize(), all.size());
        return new PageResponse<>(all.subList(from, to), page.page(), page.pageSize(), all.size());
    }

    /**
     * The result of a meeting, written in the transaction that marks the meeting done (activities.meeting). It
     * belongs to the record the meeting belongs to and is dated when the meeting started, or now if that is
     * still ahead.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordMeetingResult(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            UUID meetingId,
            ActivityType type,
            String content,
            Instant startedAt) {
        CurrentMember member = currentUser.requireMember();
        Instant now = clock.instant();
        activityRepository.save(Activity.record(
                customerId,
                leadId,
                projectId,
                type,
                content.strip(),
                startedAt.isBefore(now) ? startedAt : now,
                Optional.of(meetingId),
                now,
                member.userId(),
                member.teamId()));
        activityRepository.flush();
    }

    /**
     * An email received on a record, saved by the member who sends it to the record from the inbox, dated when
     * it arrived (inbox module, through activities.spi.MessageActivityService). The record is locked by the caller.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordReceivedMessage(WorkRecord record, String content, Instant receivedAt) {
        CurrentMember member = currentUser.requireMember();
        Instant now = clock.instant();
        Activity activity = activityRepository.save(Activity.record(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                ActivityType.EMAIL,
                content,
                receivedAt.isAfter(now) ? now : receivedAt,
                Optional.empty(),
                now,
                member.userId(),
                member.teamId()));
        activityRepository.flush();
        return activity.getId();
    }

    /**
     * An email a member sent before its conversation had a record (docs/adr/0019), filed when the conversation is
     * linked: it belongs to whoever sent it and is dated when it was sent. The caller locked the record.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordSentMessage(
            WorkRecord record, String content, Instant sentAt, UUID senderId, Optional<UUID> senderTeamId) {
        Instant now = clock.instant();
        Activity activity = activityRepository.save(Activity.record(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                ActivityType.EMAIL,
                content,
                sentAt.isAfter(now) ? now : sentAt,
                Optional.empty(),
                now,
                senderId,
                senderTeamId));
        activityRepository.flush();
        return activity.getId();
    }

    /**
     * A reply to a message the CRM sent, filed on that record with nobody signed in: it belongs to whoever sent the
     * message, who gets a REPLY_RECEIVED notification (inbox webhook, through activities.spi.MessageActivityService). The caller locked the customer.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordReplyReceived(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            UUID ownerId,
            Optional<UUID> teamId,
            String content,
            Instant receivedAt) {
        Instant now = clock.instant();
        Activity activity = activityRepository.save(Activity.record(
                customerId,
                leadId,
                projectId,
                ActivityType.EMAIL,
                content,
                receivedAt.isAfter(now) ? now : receivedAt,
                Optional.empty(),
                now,
                ownerId,
                teamId));
        activityRepository.flush();
        // Whoever sent the message is told that the answer came, once until they read the notice
        notificationService.notifyOnce(
                ownerId,
                NotificationType.REPLY_RECEIVED,
                leadId.isPresent()
                        ? NotificationEntityType.LEAD
                        : projectId.isPresent() ? NotificationEntityType.PROJECT : NotificationEntityType.CUSTOMER,
                leadId.or(() -> projectId).orElse(customerId));
        return activity.getId();
    }

    /**
     * An email or SMS sent from, or received on, a record (messaging and inbox modules, through
     * activities.spi.MessageActivityService). The record is locked by the caller.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordMessage(WorkRecord record, ActivityType type, String content) {
        if (type != ActivityType.EMAIL && type != ActivityType.SMS) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Only an email or SMS is recorded this way");
        }
        CurrentMember member = currentUser.requireMember();
        Instant now = clock.instant();
        Activity activity = activityRepository.save(Activity.record(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                type,
                content,
                now,
                Optional.empty(),
                now,
                member.userId(),
                member.teamId()));
        activityRepository.flush();
        return activity.getId();
    }

    /**
     * Writes a NOTE activity dated now, by the signed-in member, for the system's own records such as a signed
     * checklist (docs/adr/0010-delivery-wrap-up.md). The record is locked by the caller. Returns its id.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordNote(WorkRecord record, String content) {
        CurrentMember member = currentUser.requireMember();
        Instant now = clock.instant();
        Activity activity = activityRepository.save(Activity.record(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                ActivityType.NOTE,
                content,
                now,
                Optional.empty(),
                now,
                member.userId(),
                member.teamId()));
        activityRepository.flush();
        return activity.getId();
    }

    /** The colleagues named in a note are told, when each is an active member who may open the record. */
    private void mention(CreateActivityRequest request, WorkRecord record, CurrentMember member) {
        Set<UUID> ids = new LinkedHashSet<>(orEmpty(request.mentionIds()).orElse(List.of()));
        if (ids.isEmpty()) {
            return;
        }
        if (request.type() != ActivityType.NOTE) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "Only a note can tell colleagues");
        }
        if (ids.contains(member.userId())) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A note cannot tell its own writer");
        }
        for (UUID id : ids) {
            // The membership is locked for share, so deactivating the colleague waits for this note
            boolean mayOpen = memberLookupService
                    .lockActiveMember(id)
                    .flatMap(active -> memberLookupService.findActiveAccess(active.userId()))
                    .filter(record::openableBy)
                    .isPresent();
            if (!mayOpen) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "A colleague who cannot open the record");
            }
            notificationService.notify(
                    id,
                    NotificationType.MENTION,
                    record.leadId().isPresent()
                            ? NotificationEntityType.LEAD
                            : record.projectId().isPresent()
                                    ? NotificationEntityType.PROJECT
                                    : NotificationEntityType.CUSTOMER,
                    record.leadId().or(record::projectId).orElse(record.customerId()));
        }
    }

    @Transactional
    public ActivityResponse update(UUID id, UpdateActivityRequest request) {
        CurrentMember member = currentUser.requireMember();
        Activity activity = findEditable(id, member);
        activity.checkVersion(request.version());
        activity.edit(request.type(), request.content().strip(), request.occurredAt(), clock.instant());
        activityRepository.flush();
        return get(id);
    }

    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireMember();
        findEditable(id, member).delete(clock.instant());
        activityRepository.flush();
    }

    private ActivityResponse get(UUID id) {
        CurrentMember member = currentUser.requireMember();
        return response(activityQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)), member);
    }

    /** NOT_FOUND unless the member wrote the activity or is an admin. */
    private Activity findEditable(UUID id, CurrentMember member) {
        Activity activity = activityRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!activity.getOwnerId().equals(member.userId()) && !member.admin()) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        // Whoever lost the record (for example by handing it over) no longer changes what is on it
        if (!workRecordService.mayOpen(activity.getCustomerId(), activity.getLeadId(), activity.getProjectId())) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return activity;
    }

    private static ActivityResponse response(ActivityRow row, CurrentMember member) {
        return new ActivityResponse(
                row.id(),
                row.type(),
                row.content(),
                row.occurredAt(),
                row.customerId(),
                Optional.ofNullable(row.leadId()),
                Optional.ofNullable(row.projectId()),
                Optional.ofNullable(row.meetingId()),
                Optional.ofNullable(row.ownerName()).map(name -> new ActivityWriterResponse(row.ownerId(), name)),
                row.ownerId().equals(member.userId()) || member.admin(),
                row.createdAt(),
                row.version());
    }

    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }
}
