package nz.co.fernwork.crm.sales.project;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.OwnedEntity;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.SortDirection;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.hibernate.Session;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads projects into rows. JPQL, so the tenant, soft-delete and access-scope filters apply; names of the
 * status, enquiry type, owner and team come from the tables of other modules, read only. The customer names
 * are added by the service, because a project can belong to a colleague's customer.
 */
@Component
class ProjectQueries {

    /** Cards per board column; the next ones come from the list. */
    static final int CARDS_PER_COLUMN = 50;

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.sales.project.ProjectRow(
                project.id, project.name, project.customerId, project.leadId, stage.id, stage.name, stage.color,
                case when stage.outcome is not null then true else false end, enquiryType.id, enquiryType.name, project.description,
                project.siteAddress, project.amount, project.startDate, project.dueDate, project.completedAt,
                project.ownerId, owner.displayName, project.teamId, team.name, project.createdAt,
                project.updatedAt, project.version)
            """;

    /** Inner join on the status: a status in use cannot be deleted, so every project has one. */
    private static final String FROM = """
            from Project project
            join LifecycleStage stage on stage.id = project.stageId
            left join EnquiryType enquiryType on enquiryType.id = project.enquiryTypeId
            left join UserAccount owner on owner.id = project.ownerId
            left join Team team on team.id = project.teamId
            """;

    /** The statuses of the board, with their count and total, and the first rows of each. */
    record BoardColumn(ProjectStageRow stage, long count, BigDecimal total, List<ProjectRow> rows) {}

    private final EntityManager entityManager;

    ProjectQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Empty when the project does not exist, was deleted, or is outside the tenant or the access scope. */
    @Transactional(readOnly = true)
    Optional<ProjectRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT_ROW + FROM + " where project.id = :id", ProjectRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /**
     * The project just created in this transaction, read without the access-scope filter: it belongs to the
     * owner of the customer, who may be a colleague whose records the member cannot open. The reviewed
     * exception "answering a create or hand-over" of docs/architecture.md.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    ProjectRow findAfterOwnerChange(UUID id) {
        Session session = entityManager.unwrap(Session.class);
        session.disableFilter(OwnedEntity.ACCESS_SCOPE_FILTER);
        try {
            return find(id).orElseThrow();
        } finally {
            // Enabled again with the parameters of the current member (AccessScopeParameters)
            session.enableFilter(OwnedEntity.ACCESS_SCOPE_FILTER);
        }
    }

    @Transactional(readOnly = true)
    PageResponse<ProjectRow> list(
            ProjectListFilter filter, ProjectSort sort, SortDirection direction, PageParams page) {
        Where where = where(filter);
        TypedQuery<ProjectRow> items = entityManager.createQuery(
                SELECT_ROW + FROM + where.text() + orderBy(sort, direction), ProjectRow.class);
        TypedQuery<Long> count =
                entityManager.createQuery("select count(project) from Project project" + where.text(), Long.class);
        where.parameters().forEach((name, value) -> {
            items.setParameter(name, value);
            count.setParameter(name, value);
        });
        return PagedQuery.page(items, count, page);
    }

    /** Every status in order; Completed holds the projects completed since completedSince. */
    @Transactional(readOnly = true)
    List<BoardColumn> board(ProjectListFilter filter, Instant completedSince) {
        List<ProjectStageRow> stages =
                entityManager.createQuery("""
                        select new nz.co.fernwork.crm.sales.project.ProjectStageRow(
                            stage.id, stage.name, stage.color, case when stage.outcome is not null then true else false end)
                        from LifecycleStage stage
                        where cast(stage.kind as String) = 'PROJECT'
                        order by stage.position
                        """, ProjectStageRow.class).getResultList();

        Where where = where(filter);
        String text = where.text() + (where.text().isEmpty() ? " where " : " and ")
                + "(project.completedAt is null or project.completedAt >= :completedSince)";
        Map<String, Object> parameters = new HashMap<>(where.parameters());
        parameters.put("completedSince", completedSince);

        TypedQuery<Object[]> totals = entityManager.createQuery(
                "select project.stageId, count(project), coalesce(sum(project.amount), 0) from Project project" + text
                        + " group by project.stageId",
                Object[].class);
        parameters.forEach(totals::setParameter);
        Map<UUID, Object[]> totalsByStage = new HashMap<>();
        totals.getResultList().forEach(row -> totalsByStage.put((UUID) row[0], row));

        List<BoardColumn> columns = new ArrayList<>();
        for (ProjectStageRow stage : stages) {
            Object[] total = totalsByStage.get(stage.id());
            List<ProjectRow> rows = List.of();
            if (total != null) {
                TypedQuery<ProjectRow> cards = entityManager.createQuery(
                        SELECT_ROW + FROM + text + " and project.stageId = :columnStageId"
                                + " order by project.createdAt desc, project.id desc",
                        ProjectRow.class);
                parameters.forEach(cards::setParameter);
                cards.setParameter("columnStageId", stage.id());
                rows = cards.setMaxResults(CARDS_PER_COLUMN).getResultList();
            }
            columns.add(new BoardColumn(
                    stage,
                    total == null ? 0 : (Long) total[1],
                    total == null ? BigDecimal.ZERO : (BigDecimal) total[2],
                    rows));
        }
        return columns;
    }

    private record Where(String text, Map<String, Object> parameters) {}

    private static Where where(ProjectListFilter filter) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> parameters = new HashMap<>();
        filter.q().map(String::strip).filter(text -> !text.isEmpty()).ifPresent(text -> {
            String byCustomer = filter.nameCustomerIds().isEmpty() ? "" : " or project.customerId in :nameCustomerIds";
            conditions.add("(lower(project.name) like :pattern escape '\\'" + byCustomer + ")");
            if (!filter.nameCustomerIds().isEmpty()) {
                parameters.put("nameCustomerIds", filter.nameCustomerIds());
            }
            parameters.put("pattern", "%" + escapeLike(text.toLowerCase()) + "%");
        });
        filter.stageId().ifPresent(value -> {
            conditions.add("project.stageId = :stageId");
            parameters.put("stageId", value);
        });
        filter.state()
                .ifPresent(value -> conditions.add(
                        value == ProjectState.UNFINISHED
                                ? "project.completedAt is null"
                                : "project.completedAt is not null"));
        filter.ownerId().ifPresent(value -> {
            conditions.add("project.ownerId = :ownerId");
            parameters.put("ownerId", value);
        });
        filter.customerId().ifPresent(value -> {
            conditions.add("project.customerId = :customerId");
            parameters.put("customerId", value);
        });
        filter.completedFrom().ifPresent(value -> {
            conditions.add("project.completedAt >= :completedFrom");
            parameters.put("completedFrom", value);
        });
        String text = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
        return new Where(text, parameters);
    }

    /** Empty values sort last in both directions; the id breaks ties, so pages never overlap. */
    private static String orderBy(ProjectSort sort, SortDirection direction) {
        String dir = direction == SortDirection.DESC ? " desc" : " asc";
        String tie = ", project.id" + dir;
        return switch (sort) {
            case CREATED -> " order by project.createdAt" + dir + tie;
            case NAME -> " order by lower(project.name)" + dir + tie;
            case AMOUNT -> " order by project.amount" + dir + " nulls last" + tie;
            case DUE -> " order by project.dueDate" + dir + " nulls last" + tie;
            case STAGE -> " order by stage.position" + dir + ", project.createdAt desc" + tie;
        };
    }

    /** Makes % and _ in a search term match themselves. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
