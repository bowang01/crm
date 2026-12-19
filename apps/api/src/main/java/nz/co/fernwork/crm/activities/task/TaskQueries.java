package nz.co.fernwork.crm.activities.task;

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
 * Reads tasks into rows. JPQL, so the tenant and soft-delete filters apply. Tasks have no access-scope
 * filter: callers check that the member may open the record first (TaskService). Lead and project names are
 * joined through their own scope filter, so they are missing for records the member cannot open.
 */
@Component
class TaskQueries {

    private static final String SELECT = """
            select new nz.co.fernwork.crm.activities.task.TaskRow(
                task.id, task.title, task.description, task.dueAt, task.remindAt, task.status, task.completedAt,
                task.customerId, task.leadId, lead.name, task.projectId, project.name, task.ownerId,
                owner.displayName, task.createdById, task.createdAt, task.version)
            from Task task
            left join Lead lead on lead.id = task.leadId
            left join Project project on project.id = task.projectId
            left join UserAccount owner on owner.id = task.ownerId
            """;

    private final EntityManager entityManager;

    TaskQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    Optional<TaskRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT + " where task.id = :id", TaskRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /** Open tasks first, by due date (those without one last), then done ones, newest first. */
    PageResponse<TaskRow> list(TaskFilter filter, PageParams page) {
        List<String> conditions = new ArrayList<>();
        // A customer's own list holds the tasks that belong to no lead or project
        filter.customerId()
                .ifPresent(id -> conditions.add(
                        "task.customerId = :customerId and task.leadId is null and task.projectId is null"));
        filter.leadId().ifPresent(id -> conditions.add("task.leadId = :leadId"));
        filter.projectId().ifPresent(id -> conditions.add("task.projectId = :projectId"));
        filter.assigneeId().ifPresent(id -> conditions.add("task.ownerId = :assigneeId"));
        filter.status().ifPresent(status -> conditions.add("task.status = :status"));
        String where = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
        TypedQuery<TaskRow> items = entityManager.createQuery(SELECT + where + """
                         order by case when task.status = nz.co.fernwork.crm.activities.task.TaskStatus.OPEN
                                  then 0 else 1 end,
                                  task.dueAt asc nulls last, task.createdAt desc, task.id desc
                        """, TaskRow.class);
        TypedQuery<Long> count = entityManager.createQuery("select count(task) from Task task" + where, Long.class);
        for (TypedQuery<?> query : List.of(items, count)) {
            filter.customerId().ifPresent(id -> query.setParameter("customerId", id));
            filter.leadId().ifPresent(id -> query.setParameter("leadId", id));
            filter.projectId().ifPresent(id -> query.setParameter("projectId", id));
            filter.assigneeId().ifPresent(id -> query.setParameter("assigneeId", id));
            filter.status().ifPresent(status -> query.setParameter("status", status));
        }
        return PagedQuery.page(items, count, page);
    }
}
