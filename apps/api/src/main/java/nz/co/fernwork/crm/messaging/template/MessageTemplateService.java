package nz.co.fernwork.crm.messaging.template;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.template.dto.CreateMessageTemplateRequest;
import nz.co.fernwork.crm.messaging.template.dto.FilledTemplateResponse;
import nz.co.fernwork.crm.messaging.template.dto.MessageTemplateResponse;
import nz.co.fernwork.crm.messaging.template.dto.UpdateMessageTemplateRequest;
import nz.co.fernwork.crm.sales.spi.MessageRecipientService;
import nz.co.fernwork.crm.sales.spi.MessageRecipientService.Recipient;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.settings.spi.QuoteLetterheadService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Email and SMS templates of the tenant. Every member reads them; members who change the business settings
 * add, change and delete them. Filling one for a record needs access to that record.
 */
@Service
public class MessageTemplateService {

    private final MessageTemplateRepository messageTemplateRepository;
    private final MessageTemplateQueries messageTemplateQueries;
    private final WorkRecordService workRecordService;
    private final MessageRecipientService messageRecipientService;
    private final QuoteLetterheadService quoteLetterheadService;
    private final CurrentUser currentUser;
    private final Clock clock;

    MessageTemplateService(
            MessageTemplateRepository messageTemplateRepository,
            MessageTemplateQueries messageTemplateQueries,
            WorkRecordService workRecordService,
            MessageRecipientService messageRecipientService,
            QuoteLetterheadService quoteLetterheadService,
            CurrentUser currentUser,
            Clock clock) {
        this.messageTemplateRepository = messageTemplateRepository;
        this.messageTemplateQueries = messageTemplateQueries;
        this.workRecordService = workRecordService;
        this.messageRecipientService = messageRecipientService;
        this.quoteLetterheadService = quoteLetterheadService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<MessageTemplateResponse> list(Optional<MessageChannel> channel, PageParams page) {
        currentUser.requireMember();
        PageResponse<MessageTemplateRow> rows = messageTemplateQueries.list(channel, page);
        return new PageResponse<>(
                rows.items().stream().map(MessageTemplateService::response).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional
    public MessageTemplateResponse create(CreateMessageTemplateRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        String name = request.name().strip();
        if (messageTemplateRepository.existsByName(request.channel(), name)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        MessageTemplate created = messageTemplateRepository.save(MessageTemplate.create(
                request.channel(), name, request.subject().map(String::strip), request.body(), request.bodyHtml()));
        messageTemplateRepository.flush();
        return get(created.getId());
    }

    @Transactional
    public MessageTemplateResponse update(UUID id, UpdateMessageTemplateRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        MessageTemplate template = find(id);
        template.checkVersion(request.version());
        String name = request.name().strip();
        if (messageTemplateRepository.existsByNameOtherThan(template.getChannel(), name, id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        template.change(name, request.subject().map(String::strip), request.body(), request.bodyHtml());
        messageTemplateRepository.flush();
        return get(id);
    }

    @Transactional
    public void delete(UUID id) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        find(id).delete(clock.instant());
        messageTemplateRepository.flush();
    }

    /**
     * The template filled in for a reply in a conversation without a record (docs/adr/0019): the person's name as
     * given, the record's name and amount empty. Needs the inbox switch.
     */
    @Transactional(readOnly = true)
    public FilledTemplateResponse fillWithoutRecord(UUID id, String personName) {
        CurrentMember member = currentUser.require(Permission.USE_INBOX);
        MessageTemplateRow template =
                messageTemplateQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        return filled(
                template,
                new MessageFiller.Values(
                        personName,
                        Optional.empty(),
                        Optional.empty(),
                        messageTemplateQueries.userName(member.userId()).orElse(""),
                        quoteLetterheadService.current().name()));
    }

    private static FilledTemplateResponse filled(MessageTemplateRow template, MessageFiller.Values values) {
        return new FilledTemplateResponse(
                Optional.ofNullable(template.subject()).map(text -> MessageFiller.fill(text, values)),
                MessageFiller.fill(template.body(), values),
                Optional.ofNullable(template.bodyHtml()).map(html -> MessageFiller.fillHtml(html, values)));
    }

    /** The template with its words filled in for a record the member may open. */
    @Transactional(readOnly = true)
    public FilledTemplateResponse fill(UUID id, Subject subject) {
        CurrentMember member = currentUser.requireMember();
        MessageTemplateRow template =
                messageTemplateQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        WorkRecord record = workRecordService.open(subject);
        Recipient recipient = messageRecipientService.of(record);
        MessageFiller.Values values = new MessageFiller.Values(
                recipient.personName(),
                recipient.recordName(),
                recipient.amount(),
                messageTemplateQueries.userName(member.userId()).orElse(""),
                quoteLetterheadService.current().name());
        return filled(template, values);
    }

    private MessageTemplateResponse get(UUID id) {
        return messageTemplateQueries
                .find(id)
                .map(MessageTemplateService::response)
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private MessageTemplate find(UUID id) {
        return messageTemplateRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private static MessageTemplateResponse response(MessageTemplateRow row) {
        return new MessageTemplateResponse(
                row.id(),
                row.channel(),
                row.name(),
                Optional.ofNullable(row.subject()),
                row.body(),
                Optional.ofNullable(row.bodyHtml()),
                row.version());
    }
}
