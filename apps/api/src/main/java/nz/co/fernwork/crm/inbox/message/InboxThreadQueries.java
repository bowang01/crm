package nz.co.fernwork.crm.inbox.message;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.spi.Mailbox;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * Reads conversations and their received mail for the inbox. JPQL, so the tenant and soft-delete filters apply.
 * Conversations have no access-scope filter: the lists write their condition out (the member's own, or the shared
 * mailbox), and InboxThreadService decides what of a row the member may read.
 */
@Component
class InboxThreadQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.inbox.message.ConversationRow(
                conversation.id, conversation.mailbox, conversation.outsideEmail, conversation.outsideName,
                conversation.subject, conversation.lastMessageAt, conversation.customerId, conversation.leadId,
                conversation.projectId, conversation.ownerId, conversation.teamId)
            from Conversation conversation""";

    /**
     * A list shows conversations with mail of the inbox: received, or written in the business mailbox (docs/adr/0018).
     * One only sent from a record waits for an answer there.
     */
    private static final String HAS_RECEIVED = """
            exists (select 1 from InboxMessage received where received.conversationId = conversation.id)""";

    /** Mail the business received, not mail written in its mailbox. */
    private static final String HAS_INCOMING = """
            exists (select 1 from InboxMessage received where received.conversationId = conversation.id
                    and received.direction = nz.co.fernwork.crm.inbox.message.MailDirection.IN)""";

    private static final String UNREAD = """
            exists (select 1 from InboxMessage received
                    where received.conversationId = conversation.id and received.readAt is null)""";

    private static final String UNKNOWN = """
            not exists (select 1 from Customer customer
                        where lower(customer.email) = lower(conversation.outsideEmail))
            and not exists (select 1 from Lead lead where lower(lead.email) = lower(conversation.outsideEmail))""";

    private static final String RECEIVED_SELECT = """
            select new nz.co.fernwork.crm.inbox.message.ReceivedRow(
                received.id, received.conversationId, received.subject, received.body, received.attachmentNames,
                received.receivedAt, received.readAt, received.direction,
                case when received.bodyHtml is not null then true else false end)
            from InboxMessage received""";

    private final EntityManager entityManager;

    InboxThreadQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    Optional<ConversationRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where conversation.id = :id", ConversationRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** Newest first. ASSIGNED: the member owns it. SHARED: the shared mailbox. UNKNOWN only means something there. */
    PageResponse<ConversationRow> list(InboxList list, InboxFilter filter, UUID memberId, PageParams page) {
        StringBuilder where = new StringBuilder(" where ").append(HAS_RECEIVED);
        where.append(
                list == InboxList.ASSIGNED
                        ? " and conversation.ownerId = :member"
                        : " and conversation.mailbox = :mailbox");
        switch (filter) {
            case ALL -> {}
            case UNREAD -> where.append(" and ").append(UNREAD);
            case UNKNOWN -> where.append(" and ").append(UNKNOWN);
        }
        TypedQuery<ConversationRow> items = entityManager.createQuery(
                SELECT + where + " order by conversation.lastMessageAt desc, conversation.id desc",
                ConversationRow.class);
        TypedQuery<Long> count = entityManager.createQuery(
                "select count(conversation) from Conversation conversation" + where, Long.class);
        if (list == InboxList.ASSIGNED) {
            items.setParameter("member", memberId);
            count.setParameter("member", memberId);
        } else {
            items.setParameter("mailbox", Mailbox.SHARED);
            count.setParameter("mailbox", Mailbox.SHARED);
        }
        return PagedQuery.page(items, count, page);
    }

    /** The newest received messages of a conversation, newest first. */
    List<ReceivedRow> received(UUID conversationId, int limit) {
        return entityManager
                .createQuery(
                        RECEIVED_SELECT + " where received.conversationId = :id"
                                + " order by received.receivedAt desc, received.id desc",
                        ReceivedRow.class)
                .setParameter("id", conversationId)
                .setMaxResults(limit)
                .getResultList();
    }

    long countReceived(UUID conversationId) {
        return entityManager
                .createQuery(
                        "select count(received) from InboxMessage received where received.conversationId = :id",
                        Long.class)
                .setParameter("id", conversationId)
                .getSingleResult();
    }

    /** For a page of conversations: the newest message of the inbox of each, received or written in the mailbox. */
    Map<UUID, ReceivedRow> newestReceived(Collection<UUID> conversationIds) {
        Map<UUID, ReceivedRow> newest = new HashMap<>();
        if (conversationIds.isEmpty()) {
            return newest;
        }
        for (ReceivedRow row : entityManager
                .createQuery(
                        RECEIVED_SELECT + " where received.conversationId in :ids and received.receivedAt = ("
                                + "select max(other.receivedAt) from InboxMessage other"
                                + " where other.conversationId = received.conversationId)",
                        ReceivedRow.class)
                .setParameter("ids", conversationIds)
                .getResultList()) {
            newest.putIfAbsent(row.conversationId(), row);
        }
        return newest;
    }

    /** For a page of conversations: how many received messages nobody has opened. */
    Map<UUID, Long> unreadCounts(Collection<UUID> conversationIds) {
        Map<UUID, Long> counts = new HashMap<>();
        if (conversationIds.isEmpty()) {
            return counts;
        }
        for (Object[] row : entityManager
                .createQuery(
                        "select received.conversationId, count(received) from InboxMessage received"
                                + " where received.conversationId in :ids and received.readAt is null"
                                + " group by received.conversationId",
                        Object[].class)
                .setParameter("ids", conversationIds)
                .getResultList()) {
            counts.put((UUID) row[0], (Long) row[1]);
        }
        return counts;
    }

    /** Shared conversations with received mail (not only mail written in the mailbox) linked to no record yet. */
    long countUnlinkedShared() {
        return entityManager
                .createQuery(
                        "select count(conversation) from Conversation conversation where conversation.mailbox = :mailbox"
                                + " and conversation.customerId is null and " + HAS_INCOMING,
                        Long.class)
                .setParameter("mailbox", Mailbox.SHARED)
                .getSingleResult();
    }

    /**
     * Unread received messages the member is asked to deal with: in conversations they own, and with the switch
     * also in the shared mailbox.
     */
    long countUnread(UUID memberId, boolean sharedToo) {
        String where = sharedToo
                ? "(conversation.ownerId = :member or conversation.mailbox = :mailbox)"
                : "conversation.ownerId = :member";
        TypedQuery<Long> query = entityManager.createQuery(
                "select count(received) from InboxMessage received, Conversation conversation"
                        + " where conversation.id = received.conversationId and received.readAt is null and "
                        + where,
                Long.class);
        query.setParameter("member", memberId);
        if (sharedToo) {
            query.setParameter("mailbox", Mailbox.SHARED);
        }
        return query.getSingleResult();
    }
}
