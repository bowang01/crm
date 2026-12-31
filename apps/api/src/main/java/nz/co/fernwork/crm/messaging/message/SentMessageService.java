package nz.co.fernwork.crm.messaging.message;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MessageActivityService;
import nz.co.fernwork.crm.messaging.conversation.ConversationService;
import nz.co.fernwork.crm.messaging.mailbox.MailboxSendService;
import nz.co.fernwork.crm.messaging.mailbox.MailboxSendService.Route;
import nz.co.fernwork.crm.messaging.message.dto.MessageContextResponse;
import nz.co.fernwork.crm.messaging.message.dto.SendEmailRequest;
import nz.co.fernwork.crm.messaging.message.dto.SendSmsRequest;
import nz.co.fernwork.crm.messaging.message.dto.SentMessageResponse;
import nz.co.fernwork.crm.messaging.message.dto.SentMessageResponse.SenderResponse;
import nz.co.fernwork.crm.messaging.spi.InvoiceAttachmentSource;
import nz.co.fernwork.crm.messaging.template.MessageChannel;
import nz.co.fernwork.crm.sales.spi.MessageRecipientService;
import nz.co.fernwork.crm.sales.spi.MessageRecipientService.Recipient;
import nz.co.fernwork.crm.sales.spi.QuoteDocumentService;
import nz.co.fernwork.crm.sales.spi.QuoteDocumentService.QuoteLinks;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes the emails and SMS members send from a customer, lead or project (docs/adr/0007-email-sms-and-inbox.md).
 * Sending only saves the message (QUEUED) and its activity; a background job hands it to the provider after the
 * commit. Whoever may open the record may send from it and sees what colleagues sent. The text is never logged.
 */
@Service
public class SentMessageService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final SentMessageRepository sentMessageRepository;
    private final SentMessageQueries sentMessageQueries;
    private final WorkRecordService workRecordService;
    private final MessageRecipientService messageRecipientService;
    private final QuoteDocumentService quoteDocumentService;
    private final InvoiceAttachmentSource invoiceAttachmentSource;
    private final MessageActivityService messageActivityService;
    private final SendMessageJob sendMessageJob;
    private final ConversationService conversationService;
    private final MailboxSendService mailboxSendService;
    private final MessageAttachmentService messageAttachmentService;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final int smsDailyLimit;
    private final int emailDailyLimit;
    private final boolean replyByInbox;
    private final String messageIdDomain;

    SentMessageService(
            SentMessageRepository sentMessageRepository,
            SentMessageQueries sentMessageQueries,
            WorkRecordService workRecordService,
            MessageRecipientService messageRecipientService,
            QuoteDocumentService quoteDocumentService,
            InvoiceAttachmentSource invoiceAttachmentSource,
            MessageActivityService messageActivityService,
            SendMessageJob sendMessageJob,
            ConversationService conversationService,
            MailboxSendService mailboxSendService,
            MessageAttachmentService messageAttachmentService,
            CurrentUser currentUser,
            Clock clock,
            @Value("${crm.messaging.sms-daily-limit:100}") int smsDailyLimit,
            @Value("${crm.messaging.email-daily-limit:500}") int emailDailyLimit,
            @Value("${crm.messaging.inbound-domain:}") String inboundDomain,
            @Value("${crm.messaging.from-address:}") String fromAddress) {
        this.sentMessageRepository = sentMessageRepository;
        this.sentMessageQueries = sentMessageQueries;
        this.workRecordService = workRecordService;
        this.messageRecipientService = messageRecipientService;
        this.quoteDocumentService = quoteDocumentService;
        this.invoiceAttachmentSource = invoiceAttachmentSource;
        this.messageActivityService = messageActivityService;
        this.sendMessageJob = sendMessageJob;
        this.conversationService = conversationService;
        this.mailboxSendService = mailboxSendService;
        this.messageAttachmentService = messageAttachmentService;
        this.currentUser = currentUser;
        this.clock = clock;
        this.smsDailyLimit = smsDailyLimit;
        this.emailDailyLimit = emailDailyLimit;
        this.replyByInbox = !inboundDomain.isBlank();
        this.messageIdDomain = MessageIds.domainOf(fromAddress);
    }

    /** The messages sent from one record, newest first, for whoever may open it. */
    @Transactional(readOnly = true)
    public PageResponse<SentMessageResponse> list(Subject subject, PageParams page) {
        workRecordService.open(subject);
        PageResponse<SentMessageRow> rows = subject.leadId().isPresent()
                ? sentMessageQueries.listForLead(subject.leadId().get(), page)
                : subject.projectId().isPresent()
                        ? sentMessageQueries.listForProject(subject.projectId().get(), page)
                        : sentMessageQueries.listForCustomer(
                                subject.customerId().get(), page);
        return new PageResponse<>(
                rows.items().stream().map(SentMessageService::response).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    /** The email and phone a message from this record goes to by default. */
    @Transactional(readOnly = true)
    public MessageContextResponse context(Subject subject) {
        currentUser.requireMember();
        Recipient recipient = messageRecipientService.of(workRecordService.open(subject));
        return new MessageContextResponse(recipient.email(), recipient.phone());
    }

    @Transactional
    public SentMessageResponse sendEmail(SendEmailRequest request) {
        Optional<UUID> replyIn = orEmpty(request.conversationId());
        boolean noRecord = orEmpty(request.customerId()).isEmpty()
                && orEmpty(request.leadId()).isEmpty()
                && orEmpty(request.projectId()).isEmpty();
        if (noRecord && replyIn.isPresent()) {
            return replyWithoutRecord(request, replyIn.get());
        }
        CurrentMember member = currentUser.requireMember();
        Subject subject =
                new Subject(orEmpty(request.customerId()), orEmpty(request.leadId()), orEmpty(request.projectId()));
        WorkRecord record = workRecordService.lock(subject);
        Optional<UUID> quoteId = orEmpty(request.quoteId());
        quoteId.ifPresent(id -> checkQuoteBelongs(member, id, record));
        Optional<UUID> invoiceId = orEmpty(request.invoiceId());
        invoiceId.ifPresent(id -> invoiceAttachmentSource.requireSendable(id, record.projectId()));
        if (sentMessageQueries.countSince(MessageChannel.EMAIL, clock.instant().minus(Duration.ofHours(24)))
                >= emailDailyLimit) {
            throw new CrmException(ErrorCode.TOO_MANY_REQUESTS, "The daily email limit is reached");
        }
        Route route = mailboxSendService.route();
        if (route == Route.NEEDS_RECONNECT) {
            throw new CrmException(ErrorCode.MAILBOX_NEEDS_RECONNECT, "The business mailbox needs a new app password");
        }
        String to = request.to().strip();
        String subjectLine = request.subject().strip();
        EmailBody body = EmailBody.of(orEmpty(request.body()), orEmpty(request.bodyHtml()));
        List<UUID> attachmentIds = orEmpty(request.attachmentIds()).orElse(List.of());
        // A reply joins its conversation (locked after the record); any other email starts one on the record
        replyIn.ifPresent(id -> conversationService.replied(id, record, to));
        UUID conversationId = replyIn.orElseGet(() -> conversationService.startForSent(record, to, subjectLine));
        UUID activityId = messageActivityService.recordEmail(record, subjectLine + "\n\n" + body.text());
        SentMessage message = sentMessageRepository.save(SentMessage.queue(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                member.userId(),
                member.teamId(),
                MessageChannel.EMAIL,
                to,
                Optional.of(subjectLine),
                body.text(),
                body.html(),
                quoteId,
                invoiceId,
                activityId,
                // Replies to the business mailbox come back through it, not through a platform reply address
                replyByInbox && route == Route.PLATFORM ? Optional.of(newToken()) : Optional.empty(),
                Optional.of(conversationId),
                Optional.of(MessageIds.newMessageId(messageIdDomain))));
        sentMessageRepository.flush();
        messageAttachmentService.attach(attachmentIds, member.userId(), message.getId());
        return queued(message, member);
    }

    /**
     * A reply in a conversation of the shared mailbox that has no record yet (docs/adr/0019): for members with the
     * inbox switch, without an activity; it is filed on the record when the conversation is linked. A quote or an
     * invoice is sent from its record only.
     */
    private SentMessageResponse replyWithoutRecord(SendEmailRequest request, UUID conversationId) {
        CurrentMember member = currentUser.require(Permission.USE_INBOX);
        if (orEmpty(request.quoteId()).isPresent()
                || orEmpty(request.invoiceId()).isPresent()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A quote or an invoice is sent from its record");
        }
        if (sentMessageQueries.countSince(MessageChannel.EMAIL, clock.instant().minus(Duration.ofHours(24)))
                >= emailDailyLimit) {
            throw new CrmException(ErrorCode.TOO_MANY_REQUESTS, "The daily email limit is reached");
        }
        Route route = mailboxSendService.route();
        if (route == Route.NEEDS_RECONNECT) {
            throw new CrmException(ErrorCode.MAILBOX_NEEDS_RECONNECT, "The business mailbox needs a new app password");
        }
        String to = request.to().strip();
        String subjectLine = request.subject().strip();
        EmailBody body = EmailBody.of(orEmpty(request.body()), orEmpty(request.bodyHtml()));
        List<UUID> attachmentIds = orEmpty(request.attachmentIds()).orElse(List.of());
        conversationService.repliedUnlinked(conversationId, to);
        SentMessage message = sentMessageRepository.save(SentMessage.queueInConversation(
                member.userId(),
                member.teamId(),
                to,
                subjectLine,
                body.text(),
                body.html(),
                replyByInbox && route == Route.PLATFORM ? Optional.of(newToken()) : Optional.empty(),
                conversationId,
                MessageIds.newMessageId(messageIdDomain)));
        sentMessageRepository.flush();
        messageAttachmentService.attach(attachmentIds, member.userId(), message.getId());
        return queued(message, member);
    }

    @Transactional
    public SentMessageResponse sendSms(SendSmsRequest request) {
        CurrentMember member = currentUser.requireMember();
        Subject subject =
                new Subject(orEmpty(request.customerId()), orEmpty(request.leadId()), orEmpty(request.projectId()));
        WorkRecord record = workRecordService.lock(subject);
        String to = PhoneNumbers.toInternational(request.to())
                .orElseThrow(() -> new CrmException(ErrorCode.VALIDATION_FAILED, "Not a phone number"));
        String body = request.body().strip();
        if (body.isEmpty()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "An SMS needs a text");
        }
        if (sentMessageQueries.countSince(MessageChannel.SMS, clock.instant().minus(Duration.ofHours(24)))
                >= smsDailyLimit) {
            throw new CrmException(ErrorCode.TOO_MANY_REQUESTS, "The daily SMS limit is reached");
        }
        UUID activityId = messageActivityService.recordSms(record, body);
        SentMessage message = sentMessageRepository.save(SentMessage.queue(
                record.customerId(),
                record.leadId(),
                record.projectId(),
                member.userId(),
                member.teamId(),
                MessageChannel.SMS,
                to,
                Optional.empty(),
                body,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                activityId,
                Optional.empty(),
                Optional.empty(),
                Optional.empty()));
        return queued(message, member);
    }

    private SentMessageResponse queued(SentMessage message, CurrentMember member) {
        sentMessageRepository.flush();
        sendMessageJob.enqueueAfterCommit(member.tenantId(), message.getId());
        return response(sentMessageQueries.find(message.getId()).orElseThrow());
    }

    /** The quote must be one the member may see, and belong to the customer the message is for. */
    private void checkQuoteBelongs(CurrentMember member, UUID quoteId, WorkRecord record) {
        QuoteLinks quote = quoteDocumentService.find(member.tenantId(), quoteId);
        boolean sameRecord = quote.customerId().equals(record.customerId())
                && (record.leadId().isEmpty() || record.leadId().equals(quote.leadId()))
                && (record.projectId().isEmpty() || record.projectId().equals(quote.projectId()));
        if (!sameRecord) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The quote is not on this record");
        }
    }

    private static String newToken() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static SentMessageResponse response(SentMessageRow row) {
        return new SentMessageResponse(
                row.id(),
                row.channel(),
                row.toAddress(),
                Optional.ofNullable(row.subject()),
                row.body(),
                Optional.ofNullable(row.quoteId()),
                Optional.ofNullable(row.invoiceId()),
                row.status(),
                Optional.ofNullable(row.errorCode()),
                Optional.ofNullable(row.ownerName()).map(name -> new SenderResponse(row.ownerId(), name)),
                Optional.ofNullable(row.sentAt()),
                row.createdAt());
    }

    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }
}
