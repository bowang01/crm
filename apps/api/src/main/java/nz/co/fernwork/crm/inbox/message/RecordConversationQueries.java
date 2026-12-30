package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.Subject;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * The conversations linked to one record, as JPQL like InboxThreadQueries, so the tenant and soft-delete filters
 * apply; a customer's are those on no lead or project, as for its activities.
 */
@Component
class RecordConversationQueries {

    private final EntityManager entityManager;

    RecordConversationQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    PageResponse<RecordConversationRow> list(Subject subject, PageParams page) {
        String condition;
        UUID id;
        if (subject.leadId().isPresent()) {
            condition = "conversation.leadId = :id";
            id = subject.leadId().get();
        } else if (subject.projectId().isPresent()) {
            condition = "conversation.projectId = :id";
            id = subject.projectId().get();
        } else {
            condition = "conversation.customerId = :id and conversation.leadId is null"
                    + " and conversation.projectId is null";
            id = subject.customerId().orElseThrow();
        }
        TypedQuery<RecordConversationRow> items = entityManager
                .createQuery(
                        "select new nz.co.fernwork.crm.inbox.message.RecordConversationRow("
                                + "conversation.id, conversation.subject, conversation.outsideEmail,"
                                + " conversation.lastMessageAt) from Conversation conversation where " + condition
                                + " order by conversation.lastMessageAt desc, conversation.id desc",
                        RecordConversationRow.class)
                .setParameter("id", id);
        TypedQuery<Long> count = entityManager
                .createQuery("select count(conversation) from Conversation conversation where " + condition, Long.class)
                .setParameter("id", id);
        return PagedQuery.page(items, count, page);
    }

    /** The activities filed from mail received in these conversations, by conversation. */
    Map<UUID, List<UUID>> receivedActivityIds(Collection<UUID> conversationIds) {
        if (conversationIds.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery(
                        "select received.conversationId, received.activityId from InboxMessage received"
                                + " where received.conversationId in :ids and received.activityId is not null",
                        Object[].class)
                .setParameter("ids", conversationIds)
                .getResultList()
                .stream()
                .collect(Collectors.groupingBy(
                        row -> (UUID) row[0], Collectors.mapping(row -> (UUID) row[1], Collectors.toList())));
    }
}
