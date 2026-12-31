package nz.co.fernwork.crm.inbox.message;

import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.StoredFileService;
import nz.co.fernwork.crm.inbox.live.InboxEventPublisher;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.LinkedTo;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.MessageHtmlResponse;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.Ref;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.Sender;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.ThreadAttachment;
import nz.co.fernwork.crm.inbox.message.dto.ConversationResponse.ThreadMessage;
import nz.co.fernwork.crm.inbox.message.dto.ConversationSummaryResponse;
import nz.co.fernwork.crm.inbox.message.dto.InboxSummaryResponse;
import nz.co.fernwork.crm.inbox.message.dto.LinkConversationRequest;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService.SentEmail;
import nz.co.fernwork.crm.messaging.spi.Mailbox;
import nz.co.fernwork.crm.pool.spi.PoolConversationService;
import nz.co.fernwork.crm.sales.spi.SenderMatchService;
import nz.co.fernwork.crm.sales.spi.SenderMatchService.MatchedRecord;
import nz.co.fernwork.crm.sales.spi.SenderMatchService.SenderMatch;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.settings.spi.InboxLeadSourceService;
import nz.co.fernwork.crm.shared.mail.EmailHtml;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.FileResponses;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.MemberAccess;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The inbox as conversations (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). Who sees what:
 * Assigned to me is every member's own; the shared mailbox needs the switch "use the inbox"; a linked
 * conversation's text follows its record, so a member with the switch who cannot open the record sees only that
 * it exists. Text is never logged.
 */
@Service
public class InboxThreadService {

    /** A thread shows the newest messages; older ones stay on the record's activities. */
    static final int THREAD_LIMIT = 200;

    private static final int SNIPPET_LENGTH = 160;

    /** Where a file of a received mail is served. */
    static final String ATTACHMENT_PATH = "/api/v1/inbox/attachments/";

    private final InboxThreadQueries inboxThreadQueries;
    private final InboxMessageRepository inboxMessageRepository;
    private final InboxConversationService inboxConversationService;
    private final WorkRecordService workRecordService;
    private final SenderMatchService senderMatchService;
    private final MemberLookupService memberLookupService;
    private final ConversationFiling conversationFiling;
    private final PoolConversationService poolConversationService;
    private final InboxLeadSourceService inboxLeadSourceService;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final InboxEventPublisher inboxEventPublisher;
    private final InboxAttachmentRepository attachmentRepository;
    private final StoredFileService storedFileService;

    InboxThreadService(
            InboxThreadQueries inboxThreadQueries,
            InboxMessageRepository inboxMessageRepository,
            InboxConversationService inboxConversationService,
            WorkRecordService workRecordService,
            SenderMatchService senderMatchService,
            MemberLookupService memberLookupService,
            ConversationFiling conversationFiling,
            PoolConversationService poolConversationService,
            InboxLeadSourceService inboxLeadSourceService,
            CurrentUser currentUser,
            Clock clock,
            InboxEventPublisher inboxEventPublisher,
            InboxAttachmentRepository attachmentRepository,
            StoredFileService storedFileService) {
        this.inboxThreadQueries = inboxThreadQueries;
        this.inboxMessageRepository = inboxMessageRepository;
        this.inboxConversationService = inboxConversationService;
        this.workRecordService = workRecordService;
        this.senderMatchService = senderMatchService;
        this.memberLookupService = memberLookupService;
        this.conversationFiling = conversationFiling;
        this.poolConversationService = poolConversationService;
        this.inboxLeadSourceService = inboxLeadSourceService;
        this.currentUser = currentUser;
        this.clock = clock;
        this.inboxEventPublisher = inboxEventPublisher;
        this.attachmentRepository = attachmentRepository;
        this.storedFileService = storedFileService;
    }

    /** A file of a received mail, for download or preview. */
    public record AttachmentContent(String fileName, String contentType, long sizeBytes, InputStream stream) {}

    /**
     * The whole mail (docs/adr/0019): its cleaned HTML, pictures of its own parts pointing to where they are
     * served. NOT_FOUND when the message is not in the conversation, the member may not read it, or it has no HTML.
     */
    @Transactional(readOnly = true)
    public MessageHtmlResponse html(UUID conversationId, UUID messageId) {
        CurrentMember member = currentUser.requireMember();
        if (!mayRead(find(conversationId), member)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        Optional<InboxMessage> received = inboxMessageRepository
                .findById(messageId)
                .filter(message -> conversationId.equals(message.getConversationId()));
        if (received.isPresent()) {
            String html = received.get().getBodyHtml().orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
            Map<String, String> parts = new java.util.HashMap<>();
            for (InboxAttachment file : attachmentRepository.findByMessages(List.of(messageId))) {
                file.getContentId()
                        .filter(id -> file.getContentType().startsWith("image/"))
                        .ifPresent(id -> parts.put(id, ATTACHMENT_PATH + file.getId() + "/content?inline=true"));
            }
            return new MessageHtmlResponse(EmailHtml.withPartUrls(html, parts));
        }
        return new MessageHtmlResponse(inboxConversationService
                .sentHtml(conversationId, messageId)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)));
    }

    /**
     * A file of a received mail; the member must be allowed to read its conversation. NOT_FOUND otherwise. Files
     * are not scanned for viruses (docs/adr/0019), so only pictures and PDFs may be shown inline.
     */
    @Transactional(readOnly = true)
    public AttachmentContent attachment(UUID id) {
        CurrentMember member = currentUser.requireMember();
        InboxAttachment file =
                attachmentRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        InboxMessage message = inboxMessageRepository
                .findById(file.getInboxMessageId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (message.getConversationId() == null || !mayRead(find(message.getConversationId()), member)) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return new AttachmentContent(
                file.getFileName(),
                file.getContentType(),
                file.getSizeBytes(),
                storedFileService.open(file.getStorageKey()));
    }

    /** One list of the inbox, newest first. The shared mailbox needs the switch; FORBIDDEN otherwise. */
    @Transactional(readOnly = true)
    public PageResponse<ConversationSummaryResponse> list(InboxList list, InboxFilter filter, PageParams page) {
        CurrentMember member =
                list == InboxList.SHARED ? currentUser.require(Permission.USE_INBOX) : currentUser.requireMember();
        MemberAccess access = access(member);
        PageResponse<ConversationRow> rows = inboxThreadQueries.list(list, filter, member.userId(), page);
        List<UUID> ids = rows.items().stream().map(ConversationRow::id).toList();
        Map<UUID, ReceivedRow> newest = inboxThreadQueries.newestReceived(ids);
        Map<UUID, Long> unread = inboxThreadQueries.unreadCounts(ids);
        Set<UUID> inPool = list == InboxList.SHARED ? poolConversationService.conversationsInPool(ids) : Set.of();
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> summary(
                                row,
                                // The owner and team mirror the linked record's, so this is the record's own rule
                                !row.linked() || access.mayOpen(Optional.ofNullable(row.ownerId()), team(row)),
                                Optional.ofNullable(newest.get(row.id())),
                                unread.getOrDefault(row.id(), 0L),
                                inPool.contains(row.id())))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    /**
     * How many received messages wait unopened: the member's own, and with the switch the shared mailbox's; and
     * with the switch how many shared conversations nobody has linked yet (docs/adr/0018).
     */
    @Transactional(readOnly = true)
    public InboxSummaryResponse summary() {
        CurrentMember member = currentUser.requireMember();
        return new InboxSummaryResponse(
                inboxThreadQueries.countUnread(member.userId(), member.may(Permission.USE_INBOX)),
                member.may(Permission.USE_INBOX) ? inboxThreadQueries.countUnlinkedShared() : 0);
    }

    /** The thread, and who the outside address is among the records the member may open. */
    @Transactional(readOnly = true)
    public ConversationResponse get(UUID id) {
        CurrentMember member = currentUser.requireMember();
        ConversationRow row = find(id);
        return thread(row, member, mayRead(row, member));
    }

    /**
     * Marks every received message of the conversation read, for everybody who sees it. A member who may not read
     * the mail changes nothing.
     */
    @Transactional
    public ConversationResponse markRead(UUID id) {
        CurrentMember member = currentUser.requireMember();
        ConversationRow row = find(id);
        boolean mayRead = mayRead(row, member);
        if (mayRead) {
            Instant now = clock.instant();
            inboxMessageRepository.findAndLockUnreadByConversationId(id).forEach(message -> message.markRead(now));
            inboxMessageRepository.flush();
            inboxEventPublisher.changed(member.tenantId(), Optional.ofNullable(row.ownerId()));
        }
        return thread(row, member, mayRead);
    }

    /**
     * Links the conversation to a customer, lead or project the member may open, and files every received message
     * in it as an EMAIL activity there, dated when it arrived; later mail is filed by itself. Locks: the customer,
     * the lead or project, the conversation, then its messages. CONFLICT when it is linked already.
     */
    @Transactional
    public ConversationResponse link(UUID id, LinkConversationRequest request) {
        CurrentMember member = currentUser.requireMember();
        ConversationRow row = find(id);
        mayRead(row, member);
        refuseInPool(id);
        Subject subject =
                new Subject(orEmpty(request.customerId()), orEmpty(request.leadId()), orEmpty(request.projectId()));
        WorkRecord record = workRecordService.lock(subject);
        conversationFiling.linkAndFile(id, record, Optional.of(member.userId()), member.userId());
        inboxEventPublisher.changed(member.tenantId(), Optional.of(member.userId()));
        ConversationRow linked = find(id);
        return thread(linked, member, mayRead(linked, member));
    }

    /**
     * Links the conversation to a lead just made from it, in the lead's transaction (the lead is locked already and
     * may be a colleague's). FORBIDDEN when the member may not read the conversation; CONFLICT when it is linked
     * already or belongs to an open pool enquiry.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    void linkNewLead(UUID id, WorkRecord lead) {
        CurrentMember member = currentUser.requireMember();
        if (!mayRead(find(id), member)) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        refuseInPool(id);
        conversationFiling.linkAndFile(id, lead, Optional.of(member.userId()), member.userId());
        inboxEventPublisher.changed(member.tenantId(), Optional.of(member.userId()));
    }

    /** Deletes junk: an unlinked conversation of the shared mailbox that nobody answered, with its mail. */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.require(Permission.USE_INBOX);
        ConversationRow row = find(id);
        if (row.mailbox() != Mailbox.SHARED) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        refuseInPool(id);
        inboxConversationService.delete(id);
        Instant now = clock.instant();
        inboxMessageRepository.findAndLockByConversationId(id).forEach(message -> message.delete(now));
        inboxMessageRepository.flush();
        inboxEventPublisher.changed(member.tenantId(), Optional.empty());
    }

    /**
     * A conversation an open pool enquiry came from belongs to that enquiry: the lead made from it takes the
     * conversation over, so it may not be linked elsewhere or deleted first.
     */
    private void refuseInPool(UUID id) {
        if (!poolConversationService.conversationsInPool(List.of(id)).isEmpty()) {
            throw new CrmException(ErrorCode.CONFLICT, "The conversation belongs to an open pool enquiry");
        }
    }

    private ConversationRow find(UUID id) {
        return inboxThreadQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    /**
     * Whether the member may read the conversation's mail; NOT_FOUND when they may not even see it. A linked one
     * follows its record; an unlinked shared one needs the switch.
     */
    private boolean mayRead(ConversationRow row, CurrentMember member) {
        boolean sharedUser = row.mailbox() == Mailbox.SHARED && member.may(Permission.USE_INBOX);
        boolean mayRead = row.linked()
                ? workRecordService.mayOpen(
                        row.customerId(), Optional.ofNullable(row.leadId()), Optional.ofNullable(row.projectId()))
                : sharedUser;
        if (!mayRead && !sharedUser) {
            throw new CrmException(ErrorCode.NOT_FOUND);
        }
        return mayRead;
    }

    private ConversationResponse thread(ConversationRow row, CurrentMember member, boolean mayRead) {
        List<ThreadMessage> messages = new ArrayList<>();
        long total = 0;
        if (mayRead) {
            List<ReceivedRow> receivedRows = inboxThreadQueries.received(row.id(), THREAD_LIMIT);
            Map<UUID, List<InboxAttachment>> files = new java.util.HashMap<>();
            for (InboxAttachment file : attachmentRepository.findByMessages(
                    receivedRows.stream().map(ReceivedRow::id).toList())) {
                files.computeIfAbsent(file.getInboxMessageId(), key -> new ArrayList<>())
                        .add(file);
            }
            for (ReceivedRow received : receivedRows) {
                messages.add(new ThreadMessage(
                        received.id(),
                        received.direction() == MailDirection.OUT
                                ? ThreadDirection.MAILBOX_SENT
                                : ThreadDirection.RECEIVED,
                        received.receivedAt(),
                        Optional.ofNullable(received.subject()),
                        received.body(),
                        received.attachmentNames(),
                        files.getOrDefault(received.id(), List.of()).stream()
                                // A picture shown inside the HTML is not listed again
                                .filter(file -> !(file.isInline() && received.hasHtml()))
                                .map(file -> new ThreadAttachment(
                                        file.getId(),
                                        file.getFileName(),
                                        file.getContentType(),
                                        file.getSizeBytes(),
                                        "RECEIVED",
                                        file.previewable()))
                                .toList(),
                        received.hasHtml(),
                        received.readAt() != null,
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty()));
            }
            for (SentEmail sent : inboxConversationService.sentEmails(row.id(), THREAD_LIMIT)) {
                messages.add(new ThreadMessage(
                        sent.id(),
                        ThreadDirection.SENT,
                        sent.at(),
                        sent.subject(),
                        sent.body(),
                        List.of(),
                        sent.files().stream()
                                .map(file -> new ThreadAttachment(
                                        file.id(),
                                        file.fileName(),
                                        file.contentType(),
                                        file.sizeBytes(),
                                        "SENT",
                                        FileResponses.previewable(file.contentType())))
                                .toList(),
                        sent.hasHtml(),
                        true,
                        Optional.of(sent.status()),
                        sent.errorCode(),
                        sent.senderName()));
            }
            total = inboxThreadQueries.countReceived(row.id()) + inboxConversationService.countSent(row.id());
        }
        messages.sort(Comparator.comparing(ThreadMessage::at).thenComparing(ThreadMessage::id));
        List<ThreadMessage> newest = messages.subList(Math.max(0, messages.size() - THREAD_LIMIT), messages.size());
        boolean inPool = !row.linked()
                && !poolConversationService
                        .conversationsInPool(List.of(row.id()))
                        .isEmpty();
        return new ConversationResponse(
                row.id(),
                row.outsideEmail(),
                Optional.ofNullable(row.outsideName()),
                Optional.ofNullable(row.subject()),
                linkedTo(row),
                inPool,
                mayRead,
                // An open pool enquiry is answered by whoever takes it (docs/adr/0019)
                mayRead
                        && (row.linked()
                                || (row.mailbox() == Mailbox.SHARED && member.may(Permission.USE_INBOX) && !inPool)),
                sender(row.outsideEmail(), member),
                List.copyOf(newest),
                total,
                inboxLeadSourceService.current());
    }

    private Sender sender(String email, CurrentMember member) {
        SenderMatch match = senderMatchService.find(email);
        MemberAccess access = access(member);
        Optional<Ref> customer = match.customer()
                .filter(c -> access.mayOpen(c.ownerId(), c.teamId()))
                .map(InboxThreadService::ref);
        return new Sender(match.known(), customer, openable(match.leads(), access), openable(match.projects(), access));
    }

    private MemberAccess access(CurrentMember member) {
        return memberLookupService
                .findActiveAccess(member.userId())
                .orElseThrow(() -> new CrmException(ErrorCode.FORBIDDEN));
    }

    private static List<Ref> openable(List<MatchedRecord> records, MemberAccess access) {
        return records.stream()
                .filter(record -> access.mayOpen(record.ownerId(), record.teamId()))
                .map(InboxThreadService::ref)
                .toList();
    }

    private static Ref ref(MatchedRecord record) {
        return new Ref(record.id(), record.name(), record.closed());
    }

    private static ConversationSummaryResponse summary(
            ConversationRow row, boolean mayRead, Optional<ReceivedRow> newest, long unread, boolean inPool) {
        Optional<String> snippet = newest.filter(received -> mayRead).map(received -> {
            String flat = received.body().replaceAll("\\s+", " ").strip();
            return flat.length() > SNIPPET_LENGTH ? flat.substring(0, SNIPPET_LENGTH) : flat;
        });
        return new ConversationSummaryResponse(
                row.id(),
                row.outsideEmail(),
                Optional.ofNullable(row.outsideName()),
                Optional.ofNullable(row.subject()),
                snippet,
                row.lastMessageAt(),
                unread,
                linkedTo(row),
                inPool);
    }

    private static Optional<LinkedTo> linkedTo(ConversationRow row) {
        return Optional.ofNullable(row.customerId())
                .map(customerId -> new LinkedTo(
                        customerId, Optional.ofNullable(row.leadId()), Optional.ofNullable(row.projectId())));
    }

    private static Optional<UUID> team(ConversationRow row) {
        return Optional.ofNullable(row.teamId());
    }

    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }
}
