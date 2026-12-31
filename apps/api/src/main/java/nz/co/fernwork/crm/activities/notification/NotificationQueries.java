package nz.co.fernwork.crm.activities.notification;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * Reads the notifications of one user. JPQL, so the tenant and soft-delete filters apply; the user id is
 * always the signed-in member. The record names are joined through the scope filter of their own model, so
 * they are missing for records the member can no longer open.
 */
@Component
class NotificationQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.activities.notification.NotificationRow(
                notification.id, notification.type, notification.entityType, notification.entityId,
                coalesce(lead.name, project.name, customer.name, task.title),
                notification.readAt, notification.createdAt)
            from Notification notification
            left join Lead lead on notification.entityType = nz.co.fernwork.crm.activities.notification.NotificationEntityType.LEAD
                 and lead.id = notification.entityId
            left join Project project on notification.entityType = nz.co.fernwork.crm.activities.notification.NotificationEntityType.PROJECT
                 and project.id = notification.entityId
            left join Customer customer on notification.entityType = nz.co.fernwork.crm.activities.notification.NotificationEntityType.CUSTOMER
                 and customer.id = notification.entityId
            left join Task task on notification.entityType = nz.co.fernwork.crm.activities.notification.NotificationEntityType.TASK
                 and task.id = notification.entityId
            where notification.userId = :userId
            """;

    private final EntityManager entityManager;

    NotificationQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Newest first; unread only when asked. */
    PageResponse<NotificationRow> list(UUID userId, boolean unreadOnly, PageParams page) {
        String unread = unreadOnly ? " and notification.readAt is null" : "";
        TypedQuery<NotificationRow> items = entityManager
                .createQuery(
                        SELECT + unread + " order by notification.createdAt desc, notification.id desc",
                        NotificationRow.class)
                .setParameter("userId", userId);
        TypedQuery<Long> count = entityManager
                .createQuery(
                        "select count(notification) from Notification notification"
                                + " where notification.userId = :userId" + unread,
                        Long.class)
                .setParameter("userId", userId);
        return PagedQuery.page(items, count, page);
    }
}
