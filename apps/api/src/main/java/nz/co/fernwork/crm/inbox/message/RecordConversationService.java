package nz.co.fernwork.crm.inbox.message;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import nz.co.fernwork.crm.inbox.message.dto.RecordConversationResponse;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The conversations of a customer, lead or project with the activities filed from them, for grouping the record's
 * emails. A linked conversation follows its record, so whoever may open the record may see them; the inbox switch
 * is not needed.
 */
@Service
public class RecordConversationService {

    private final RecordConversationQueries queries;
    private final InboxConversationService inboxConversationService;
    private final WorkRecordService workRecordService;

    RecordConversationService(
            RecordConversationQueries queries,
            InboxConversationService inboxConversationService,
            WorkRecordService workRecordService) {
        this.queries = queries;
        this.inboxConversationService = inboxConversationService;
        this.workRecordService = workRecordService;
    }

    @Transactional(readOnly = true)
    public PageResponse<RecordConversationResponse> list(Subject subject, PageParams page) {
        workRecordService.open(subject);
        PageResponse<RecordConversationRow> rows = queries.list(subject, page);
        List<UUID> ids = rows.items().stream().map(RecordConversationRow::id).toList();
        Map<UUID, List<UUID>> received = queries.receivedActivityIds(ids);
        Map<UUID, List<UUID>> sent = inboxConversationService.sentActivityIds(ids);
        List<RecordConversationResponse> items = rows.items().stream()
                .map(row -> new RecordConversationResponse(
                        row.id(),
                        Optional.ofNullable(row.subject()),
                        row.outsideEmail(),
                        row.lastMessageAt(),
                        Stream.concat(
                                        received.getOrDefault(row.id(), List.of()).stream(),
                                        sent.getOrDefault(row.id(), List.of()).stream())
                                .distinct()
                                .toList()))
                .toList();
        return new PageResponse<>(items, rows.page(), rows.pageSize(), rows.total());
    }
}
