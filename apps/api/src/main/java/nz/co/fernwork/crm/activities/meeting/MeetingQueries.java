package nz.co.fernwork.crm.activities.meeting;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Component;

/**
 * Reads meetings into rows. JPQL, so the tenant and soft-delete filters apply. Meetings have no access-scope
 * filter: callers check that the member may open the record first (MeetingService). Lead and project names
 * are joined through their own scope filter, so they are missing for records the member cannot open.
 */
@Component
class MeetingQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.activities.meeting.MeetingRow(
                meeting.id, meeting.type, meeting.title, meeting.startsAt, meeting.durationMinutes, meeting.place,
                meeting.attendees, meeting.note, meeting.doneAt, meeting.customerId, meeting.leadId, lead.name,
                meeting.projectId, project.name, meeting.ownerId, owner.displayName, meeting.createdById,
                meeting.createdAt, meeting.joinUrl, meeting.calendarSyncState, meeting.calendarError, meeting.version)
            from Meeting meeting
            left join Lead lead on lead.id = meeting.leadId
            left join Project project on project.id = meeting.projectId
            left join UserAccount owner on owner.id = meeting.ownerId
            """;

    private final EntityManager entityManager;

    MeetingQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    Optional<MeetingRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where meeting.id = :id", MeetingRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** Planned meetings first, the soonest first, then done ones, the latest first. */
    PageResponse<MeetingRow> list(MeetingFilter filter, PageParams page) {
        List<String> conditions = new ArrayList<>();
        // A customer's own list holds the meetings that belong to no lead or project
        filter.customerId()
                .ifPresent(id -> conditions.add(
                        "meeting.customerId = :customerId and meeting.leadId is null and meeting.projectId is null"));
        filter.leadId().ifPresent(id -> conditions.add("meeting.leadId = :leadId"));
        filter.projectId().ifPresent(id -> conditions.add("meeting.projectId = :projectId"));
        filter.ownerId().ifPresent(id -> conditions.add("meeting.ownerId = :ownerId"));
        filter.state()
                .ifPresent(state -> conditions.add(
                        state == MeetingState.PLANNED ? "meeting.doneAt is null" : "meeting.doneAt is not null"));
        filter.from().ifPresent(from -> conditions.add("meeting.startsAt >= :from"));
        filter.to().ifPresent(to -> conditions.add("meeting.startsAt < :to"));
        String where = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
        TypedQuery<MeetingRow> items = entityManager.createQuery(SELECT + where + """
                         order by case when meeting.doneAt is null then 0 else 1 end,
                                  case when meeting.doneAt is null then meeting.startsAt end asc nulls last,
                                  meeting.startsAt desc, meeting.id desc
                        """, MeetingRow.class);
        TypedQuery<Long> count =
                entityManager.createQuery("select count(meeting) from Meeting meeting" + where, Long.class);
        for (TypedQuery<?> query : List.of(items, count)) {
            filter.customerId().ifPresent(id -> query.setParameter("customerId", id));
            filter.leadId().ifPresent(id -> query.setParameter("leadId", id));
            filter.projectId().ifPresent(id -> query.setParameter("projectId", id));
            filter.ownerId().ifPresent(id -> query.setParameter("ownerId", id));
            filter.from().ifPresent(from -> query.setParameter("from", from));
            filter.to().ifPresent(to -> query.setParameter("to", to));
        }
        return PagedQuery.page(items, count, page);
    }
}
