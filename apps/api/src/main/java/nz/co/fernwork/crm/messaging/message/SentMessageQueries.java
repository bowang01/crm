package nz.co.fernwork.crm.messaging.message;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.template.MessageChannel;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * Reads sent messages into rows. JPQL, so the tenant and soft-delete filters apply. Messages have no
 * access-scope filter: callers check that the member may open the record first (SentMessageService).
 */
@Component
class SentMessageQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.messaging.message.SentMessageRow(
                message.id, message.channel, message.toAddress, message.subject, message.body, message.quoteId,
                message.invoiceId,
                message.status, message.errorCode, message.ownerId, owner.displayName, message.sentAt,
                message.createdAt)
            from SentMessage message
            left join UserAccount owner on owner.id = message.ownerId
            """;

    private final EntityManager entityManager;

    SentMessageQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    Optional<SentMessageRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where message.id = :id", SentMessageRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** The messages of a customer that belong to no lead or project, newest first. */
    PageResponse<SentMessageRow> listForCustomer(UUID customerId, PageParams page) {
        return list(
                "message.customerId = :id and message.leadId is null and message.projectId is null", customerId, page);
    }

    PageResponse<SentMessageRow> listForLead(UUID leadId, PageParams page) {
        return list("message.leadId = :id", leadId, page);
    }

    PageResponse<SentMessageRow> listForProject(UUID projectId, PageParams page) {
        return list("message.projectId = :id", projectId, page);
    }

    /** How many messages of the channel the tenant has written since the time, for the daily limits. */
    long countSince(MessageChannel channel, Instant since) {
        return entityManager
                .createQuery(
                        "select count(message) from SentMessage message"
                                + " where message.channel = :channel and message.createdAt >= :since",
                        Long.class)
                .setParameter("channel", channel)
                .setParameter("since", since)
                .getSingleResult();
    }

    private PageResponse<SentMessageRow> list(String where, UUID id, PageParams page) {
        var items = entityManager
                .createQuery(
                        SELECT + " where " + where + " order by message.createdAt desc, message.id desc",
                        SentMessageRow.class)
                .setParameter("id", id);
        var count = entityManager
                .createQuery("select count(message) from SentMessage message where " + where, Long.class)
                .setParameter("id", id);
        return PagedQuery.page(items, count, page);
    }
}
