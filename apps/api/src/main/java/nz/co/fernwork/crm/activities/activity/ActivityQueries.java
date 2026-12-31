package nz.co.fernwork.crm.activities.activity;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * Reads activities into rows. JPQL, so the tenant and soft-delete filters apply. Activities have no
 * access-scope filter: callers check that the member may open the record first (ActivityService).
 */
@Component
class ActivityQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.activities.activity.ActivityRow(
                activity.id, activity.type, activity.content, activity.occurredAt, activity.customerId,
                activity.leadId, activity.projectId, activity.meetingId, activity.ownerId, owner.displayName,
                activity.createdAt, activity.version)
            from Activity activity
            left join UserAccount owner on owner.id = activity.ownerId
            """;

    private final EntityManager entityManager;

    ActivityQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** The display name of a user, for the text of a hand-over note. */
    Optional<String> userName(UUID userId) {
        return entityManager
                .createQuery("select account.displayName from UserAccount account where account.id = :id", String.class)
                .setParameter("id", userId)
                .getResultStream()
                .findFirst();
    }

    Optional<ActivityRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where activity.id = :id", ActivityRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** The activities of a customer that belong to no lead or project, newest first. */
    PageResponse<ActivityRow> listForCustomer(UUID customerId, PageParams page) {
        return list(
                "activity.customerId = :id and activity.leadId is null and activity.projectId is null",
                customerId,
                page);
    }

    PageResponse<ActivityRow> listForLead(UUID leadId, PageParams page) {
        return list("activity.leadId = :id", leadId, page);
    }

    /** Those of the project, and those of its lead from before it was won. */
    PageResponse<ActivityRow> listForProject(UUID projectId, PageParams page) {
        return list("activity.projectId = :id", projectId, page);
    }

    private PageResponse<ActivityRow> list(String condition, UUID id, PageParams page) {
        TypedQuery<ActivityRow> items = entityManager
                .createQuery(
                        SELECT + " where " + condition + " order by activity.occurredAt desc, activity.id desc",
                        ActivityRow.class)
                .setParameter("id", id);
        TypedQuery<Long> count = entityManager
                .createQuery("select count(activity) from Activity activity where " + condition, Long.class)
                .setParameter("id", id);
        return PagedQuery.page(items, count, page);
    }
}
