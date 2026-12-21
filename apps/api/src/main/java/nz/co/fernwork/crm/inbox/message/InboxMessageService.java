package nz.co.fernwork.crm.inbox.message;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MessageActivityService;
import nz.co.fernwork.crm.inbox.message.dto.InboxMessageResponse;
import nz.co.fernwork.crm.inbox.message.dto.InboxMessageResponse.Ref;
import nz.co.fernwork.crm.inbox.message.dto.InboxMessageResponse.SavedTo;
import nz.co.fernwork.crm.inbox.message.dto.InboxMessageResponse.Sender;
import nz.co.fernwork.crm.inbox.message.dto.InboxSummaryResponse;
import nz.co.fernwork.crm.inbox.message.dto.SaveInboxMessageRequest;
import nz.co.fernwork.crm.sales.spi.SenderMatchService;
import nz.co.fernwork.crm.sales.spi.SenderMatchService.MatchedRecord;
import nz.co.fernwork.crm.sales.spi.SenderMatchService.SenderMatch;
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
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.MemberAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The inbox for members whose role has the switch "use the inbox" (docs/adr/0007-email-sms-and-inbox.md): they
 * all see every message, because nobody owns one before it is saved. What they can do with a message follows the
 * records: saving it needs access to the record. Text is never logged.
 */
@Service
public class InboxMessageService {

    private static final int SNIPPET_LENGTH = 160;

    private final InboxMessageRepository inboxMessageRepository;
    private final InboxMessageQueries inboxMessageQueries;
    private final WorkRecordService workRecordService;
    private final SenderMatchService senderMatchService;
    private final MemberLookupService memberLookupService;
    private final MessageActivityService messageActivityService;
    private final CurrentUser currentUser;
    private final Clock clock;

    InboxMessageService(
            InboxMessageRepository inboxMessageRepository,
            InboxMessageQueries inboxMessageQueries,
            WorkRecordService workRecordService,
            SenderMatchService senderMatchService,
            MemberLookupService memberLookupService,
            MessageActivityService messageActivityService,
            CurrentUser currentUser,
            Clock clock) {
        this.inboxMessageRepository = inboxMessageRepository;
        this.inboxMessageQueries = inboxMessageQueries;
        this.workRecordService = workRecordService;
        this.senderMatchService = senderMatchService;
        this.memberLookupService = memberLookupService;
        this.messageActivityService = messageActivityService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<InboxMessageResponse> list(InboxFilter filter, PageParams page) {
        currentUser.requireInboxUser();
        PageResponse<InboxMessageRow> rows = inboxMessageQueries.list(filter, page);
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> response(row, false, Optional.empty()))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional(readOnly = true)
    public InboxSummaryResponse summary() {
        currentUser.requireInboxUser();
        return new InboxSummaryResponse(inboxMessageQueries.countUnread());
    }

    /** The whole message, and who the sender is among the records the member may open. */
    @Transactional(readOnly = true)
    public InboxMessageResponse get(UUID id) {
        CurrentMember member = currentUser.requireInboxUser();
        return detail(find(id), member);
    }

    /** Marks it as read for everybody who uses the inbox. Opening a message already read changes nothing. */
    @Transactional
    public InboxMessageResponse markRead(UUID id) {
        CurrentMember member = currentUser.requireInboxUser();
        InboxMessage message =
                inboxMessageRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        message.markRead(clock.instant());
        inboxMessageRepository.flush();
        return detail(find(id), member);
    }

    /**
     * Saves the message to a customer, lead or project the member may open, as an EMAIL activity dated when the
     * message arrived. Locks: the customer, the lead or project, then the message. CONFLICT when it is saved
     * already.
     */
    @Transactional
    public InboxMessageResponse saveTo(UUID id, SaveInboxMessageRequest request) {
        CurrentMember member = currentUser.requireInboxUser();
        Subject subject =
                new Subject(orEmpty(request.customerId()), orEmpty(request.leadId()), orEmpty(request.projectId()));
        WorkRecord record = workRecordService.lock(subject);
        InboxMessage message =
                inboxMessageRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (message.isSaved()) {
            throw new CrmException(ErrorCode.CONFLICT, "The message is saved already");
        }
        UUID activityId =
                messageActivityService.recordReceivedEmail(record, activityText(message), message.getReceivedAt());
        message.saveTo(
                record.customerId(), record.leadId(), record.projectId(), activityId, member.userId(), clock.instant());
        inboxMessageRepository.flush();
        return detail(find(id), member);
    }

    @Transactional
    public void delete(UUID id) {
        currentUser.requireInboxUser();
        InboxMessage message =
                inboxMessageRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        message.delete(clock.instant());
        inboxMessageRepository.flush();
    }

    private InboxMessageRow find(UUID id) {
        return inboxMessageQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /** The first line is the subject, then the text, so the activity reads like the mail. */
    private static String activityText(InboxMessage message) {
        String text = Optional.ofNullable(message.getSubject()).orElse("") + "\n\n" + message.getBody();
        return text.strip().length() > 10000 ? text.strip().substring(0, 10000) : text.strip();
    }

    private InboxMessageResponse detail(InboxMessageRow row, CurrentMember member) {
        SenderMatch match = senderMatchService.find(row.fromEmail());
        MemberAccess access = memberLookupService
                .findActiveAccess(member.userId())
                .orElseThrow(() -> new CrmException(ErrorCode.FORBIDDEN));
        Optional<Ref> customer = match.customer()
                .filter(c -> access.mayOpen(c.ownerId(), c.teamId()))
                .map(InboxMessageService::ref);
        Sender sender = new Sender(
                match.known(), customer, openable(match.leads(), access), openable(match.projects(), access));
        // A message saved to a colleague's record follows that record: its text is shown only to whoever may open it
        boolean mayRead = row.customerId() == null
                || workRecordService.mayOpen(
                        row.customerId(), Optional.ofNullable(row.leadId()), Optional.ofNullable(row.projectId()));
        return response(row, mayRead, Optional.of(sender));
    }

    private static List<Ref> openable(List<MatchedRecord> records, MemberAccess access) {
        return records.stream()
                .filter(record -> access.mayOpen(record.ownerId(), record.teamId()))
                .map(InboxMessageService::ref)
                .toList();
    }

    private static Ref ref(MatchedRecord record) {
        return new Ref(record.id(), record.name(), record.closed());
    }

    private static InboxMessageResponse response(InboxMessageRow row, boolean withBody, Optional<Sender> sender) {
        String flat = row.body().replaceAll("\\s+", " ").strip();
        return new InboxMessageResponse(
                row.id(),
                row.fromEmail(),
                Optional.ofNullable(row.fromName()),
                Optional.ofNullable(row.subject()),
                flat.length() > SNIPPET_LENGTH ? flat.substring(0, SNIPPET_LENGTH) : flat,
                withBody ? Optional.of(row.body()) : Optional.empty(),
                row.attachmentNames(),
                row.receivedAt(),
                row.readAt() != null,
                Optional.ofNullable(row.customerId())
                        .map(customerId -> new SavedTo(
                                customerId,
                                Optional.ofNullable(row.leadId()),
                                Optional.ofNullable(row.projectId()),
                                row.savedAt())),
                sender);
    }

    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }
}
