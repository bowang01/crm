package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/** Reads inbox messages into rows. JPQL, so the tenant and soft-delete filters apply. */
@Component
class InboxMessageQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.inbox.message.InboxMessageRow(
                message.id, message.fromEmail, message.fromName, message.subject, message.body,
                message.attachmentNames, message.receivedAt, message.readAt, message.customerId, message.leadId,
                message.projectId, message.savedAt)
            from InboxMessage message""";

    private final EntityManager entityManager;

    InboxMessageQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    Optional<InboxMessageRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where message.id = :id", InboxMessageRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /**
     * Newest first. UNKNOWN: the sender's email is no customer's and no lead's the member may see (a customer
     * of a colleague whom the member cannot open counts as unknown here; the message itself says it is known).
     */
    PageResponse<InboxMessageRow> list(InboxFilter filter, PageParams page) {
        String where = switch (filter) {
            case ALL -> "";
            case UNREAD -> " where message.readAt is null";
            case UNKNOWN -> " " + """
                     where not exists (select 1 from Customer customer
                                       where lower(customer.email) = lower(message.fromEmail))
                       and not exists (select 1 from Lead lead where lower(lead.email) = lower(message.fromEmail))""";
        };
        var items = entityManager.createQuery(
                SELECT + where + " order by message.receivedAt desc, message.id desc", InboxMessageRow.class);
        var count = entityManager.createQuery("select count(message) from InboxMessage message" + where, Long.class);
        return PagedQuery.page(items, count, page);
    }

    long countUnread() {
        return entityManager
                .createQuery("select count(message) from InboxMessage message where message.readAt is null", Long.class)
                .getSingleResult();
    }
}
