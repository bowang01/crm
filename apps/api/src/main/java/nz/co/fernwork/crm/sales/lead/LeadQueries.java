package nz.co.fernwork.crm.sales.lead;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.lead.dto.LeadBoardResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadBoardResponse.LeadBoardColumnResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadListItemResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadCustomerResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadRefResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadSourceLinkResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadResponse.LeadStageResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadStageHistoryResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadSummaryResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadSummaryResponse.LeadFollowUpResponse;
import nz.co.fernwork.crm.sales.lead.dto.LeadSummaryResponse.LeadSummaryStageResponse;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LeadOutcome;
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
 * Reads leads into records. JPQL, so the tenant, soft-delete and access-scope filters apply; names of the
 * stage, source, enquiry type, owner and team come from the tables of other modules, read only.
 */
@Component
class LeadQueries {

    /** Cards per board column; the next ones come from the list. */
    static final int CARDS_PER_COLUMN = 50;

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.sales.lead.LeadRow(
                lead.id, lead.name, lead.customerId, lead.personName, lead.companyName, lead.jobTitle, lead.phone,
                lead.email, stage.id, stage.name, stage.color, cast(stage.outcome as String), stage.needsQuote,
                enquiryType.id, enquiryType.name, lead.description, lead.siteAddress, lead.wantedDate, lead.amount,
                lead.expectedCloseDate, lead.closedAt, lead.closedReason, source.id, source.name, source.thirdParty,
                lead.sourceDetail, lead.privacyNoticeStatus, lead.privacyNotifiedAt, lead.ownerId, owner.displayName,
                lead.teamId, team.name, lead.createdAt, lead.updatedAt, lead.version)
            """;

    /** Inner join on the stage: one in use cannot be deleted, so every lead has it. The source is optional. */
    private static final String FROM = """
            from Lead lead
            join LifecycleStage stage on stage.id = lead.stageId
            left join LeadSource source on source.id = lead.sourceId
            left join EnquiryType enquiryType on enquiryType.id = lead.enquiryTypeId
            left join UserAccount owner on owner.id = lead.ownerId
            left join Team team on team.id = lead.teamId
            """;

    private final EntityManager entityManager;

    LeadQueries(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Empty when the lead does not exist, was deleted, or is outside the tenant or the access scope. */
    @Transactional(readOnly = true)
    Optional<LeadRow> find(UUID id) {
        return entityManager
                .createQuery(SELECT_ROW + FROM + " where lead.id = :id", LeadRow.class)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    /**
     * The lead just created in this transaction, read without the access-scope filter: a member may create
     * a lead for a colleague whose records they cannot open. The reviewed exception "answering a create or
     * hand-over" of docs/architecture.md.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    LeadRow findAfterOwnerChange(UUID id) {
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
    PageResponse<LeadListItemResponse> list(
            LeadListFilter filter, LeadSort sort, SortDirection direction, PageParams page) {
        Where where = where(filter);
        TypedQuery<LeadRow> items =
                entityManager.createQuery(SELECT_ROW + FROM + where.text() + orderBy(sort, direction), LeadRow.class);
        TypedQuery<Long> count =
                entityManager.createQuery("select count(lead) from Lead lead" + where.text(), Long.class);
        where.parameters().forEach((name, value) -> {
            items.setParameter(name, value);
            count.setParameter(name, value);
        });
        PageResponse<LeadRow> rows = PagedQuery.page(items, count, page);
        return new PageResponse<>(
                rows.items().stream().map(LeadQueries::toListItem).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    /** The open stages in order, then Won with the leads won since wonSince. */
    @Transactional(readOnly = true)
    LeadBoardResponse board(LeadListFilter filter, Instant wonSince) {
        List<LeadStageRow> stages =
                entityManager.createQuery("""
                        select new nz.co.fernwork.crm.sales.lead.LeadStageRow(
                            stage.id, stage.name, stage.color, cast(stage.outcome as String), stage.needsQuote)
                        from LifecycleStage stage
                        where cast(stage.kind as String) = 'LEAD'
                          and (stage.outcome is null or cast(stage.outcome as String) = 'WON')
                        order by stage.position
                        """, LeadStageRow.class).getResultList();

        Where where = where(filter);
        String text = where.text() + (where.text().isEmpty() ? " where " : " and ")
                + "(lead.closedAt is null or lead.closedAt >= :wonSince)";
        Map<String, Object> parameters = new HashMap<>(where.parameters());
        parameters.put("wonSince", wonSince);

        TypedQuery<Object[]> totals = entityManager.createQuery(
                "select lead.stageId, count(lead), coalesce(sum(lead.amount), 0) from Lead lead" + text
                        + " group by lead.stageId",
                Object[].class);
        parameters.forEach(totals::setParameter);
        Map<UUID, Object[]> totalsByStage = new HashMap<>();
        totals.getResultList().forEach(row -> totalsByStage.put((UUID) row[0], row));

        List<LeadBoardColumnResponse> columns = new ArrayList<>();
        for (LeadStageRow stage : stages) {
            Object[] total = totalsByStage.get(stage.id());
            List<LeadListItemResponse> items = List.of();
            if (total != null) {
                TypedQuery<LeadRow> cards = entityManager.createQuery(
                        SELECT_ROW + FROM + text + " and lead.stageId = :columnStageId"
                                + " order by lead.createdAt desc, lead.id desc",
                        LeadRow.class);
                parameters.forEach(cards::setParameter);
                cards.setParameter("columnStageId", stage.id());
                items = cards.setMaxResults(CARDS_PER_COLUMN).getResultList().stream()
                        .map(LeadQueries::toListItem)
                        .toList();
            }
            columns.add(new LeadBoardColumnResponse(
                    new LeadStageResponse(
                            stage.id(), stage.name(), stage.color(), outcome(stage.outcome()), stage.needsQuote()),
                    total == null ? 0 : (Long) total[1],
                    total == null ? BigDecimal.ZERO : (BigDecimal) total[2],
                    items));
        }
        return new LeadBoardResponse(wonSince, CARDS_PER_COLUMN, columns);
    }

    /** The stage changes of a lead the caller has checked it may open, newest first. */
    @Transactional(readOnly = true)
    PageResponse<LeadStageHistoryResponse> history(UUID leadId, PageParams page) {
        String from = """
                from LeadStageHistory history
                left join LifecycleStage fromStage on fromStage.id = history.fromStageId
                left join LifecycleStage toStage on toStage.id = history.toStageId
                left join UserAccount changedBy on changedBy.id = history.createdById
                where history.leadId = :leadId
                """;
        TypedQuery<LeadHistoryRow> items = entityManager
                .createQuery("""
                        select new nz.co.fernwork.crm.sales.lead.LeadHistoryRow(
                            history.id, history.fromStageId, fromStage.name, history.toStageId, toStage.name,
                            history.amount, history.reason, history.correction, history.changedAt,
                            history.createdById, changedBy.displayName)
                        """ + from + " order by history.changedAt desc, history.id desc", LeadHistoryRow.class)
                .setParameter("leadId", leadId);
        TypedQuery<Long> count = entityManager
                .createQuery(
                        "select count(history) from LeadStageHistory history where history.leadId = :leadId",
                        Long.class)
                .setParameter("leadId", leadId);
        PageResponse<LeadHistoryRow> rows = PagedQuery.page(items, count, page);
        return new PageResponse<>(
                rows.items().stream()
                        .map(row -> new LeadStageHistoryResponse(
                                row.id(),
                                ref(row.fromStageId(), row.fromStageName()),
                                ref(row.toStageId(), row.toStageName()),
                                row.fromStageId() == null,
                                Optional.ofNullable(row.amount()),
                                Optional.ofNullable(row.reason()),
                                row.correction(),
                                row.changedAt(),
                                ref(row.changedById(), row.changedByName())))
                        .toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    /** Cards on the home page follow-up list; the total comes with it. */
    static final int FOLLOW_UPS = 5;

    /** The home page figures; see LeadSummaryResponse. */
    @Transactional(readOnly = true)
    LeadSummaryResponse summary(Instant monthStart, LocalDate today) {
        List<LeadStageRow> openStages =
                entityManager.createQuery("""
                select new nz.co.fernwork.crm.sales.lead.LeadStageRow(
                    stage.id, stage.name, stage.color, cast(stage.outcome as String), stage.needsQuote)
                from LifecycleStage stage
                where cast(stage.kind as String) = 'LEAD' and stage.outcome is null
                order by stage.position
                """, LeadStageRow.class).getResultList();

        Map<UUID, Object[]> openByStage = new HashMap<>();
        entityManager
                .createQuery("""
                        select lead.stageId, count(lead), coalesce(sum(lead.amount), 0) from Lead lead
                        where lead.closedAt is null group by lead.stageId
                        """, Object[].class)
                .getResultList()
                .forEach(row -> openByStage.put((UUID) row[0], row));
        BigDecimal openQuotesAmount = BigDecimal.ZERO;
        List<LeadSummaryStageResponse> stages = new ArrayList<>();
        for (LeadStageRow stage : openStages) {
            Object[] row = openByStage.get(stage.id());
            long count = row == null ? 0 : (Long) row[1];
            BigDecimal amount = row == null ? BigDecimal.ZERO : (BigDecimal) row[2];
            stages.add(new LeadSummaryStageResponse(stage.id(), stage.name(), stage.color(), count, amount));
            openQuotesAmount = openQuotesAmount.add(amount);
        }
        long openQuotesCount = entityManager
                .createQuery(
                        "select count(lead) from Lead lead where lead.closedAt is null and lead.amount is not null",
                        Long.class)
                .getSingleResult();

        long wonCount = 0;
        long lostCount = 0;
        for (Object[] row : entityManager.createQuery("""
                        select cast(stage.outcome as String), count(lead) from Lead lead
                        join LifecycleStage stage on stage.id = lead.stageId
                        where cast(stage.outcome as String) in ('WON', 'LOST') group by stage.outcome
                        """, Object[].class).getResultList()) {
            if ("WON".equals(row[0])) {
                wonCount = (Long) row[1];
            } else {
                lostCount = (Long) row[1];
            }
        }
        Object[] won = entityManager
                .createQuery("""
                        select count(lead), coalesce(sum(lead.amount), 0) from Lead lead
                        join LifecycleStage stage on stage.id = lead.stageId
                        where cast(stage.outcome as String) = 'WON' and lead.closedAt >= :monthStart
                        """, Object[].class)
                .setParameter("monthStart", monthStart)
                .getSingleResult();

        // Follow-ups: missed close dates first (the oldest date first), then leads waiting at the first stage
        String late = " where lead.closedAt is null and lead.expectedCloseDate < :today";
        long lateCount = entityManager
                .createQuery("select count(lead) from Lead lead" + late, Long.class)
                .setParameter("today", today)
                .getSingleResult();
        List<LeadFollowUpResponse> followUps = new ArrayList<>(entityManager
                .createQuery(SELECT_ROW + FROM + late + " order by lead.expectedCloseDate, lead.id", LeadRow.class)
                .setParameter("today", today)
                .setMaxResults(FOLLOW_UPS)
                .getResultList()
                .stream()
                .map(row -> new LeadFollowUpResponse(toListItem(row), FollowUpReason.CLOSE_DATE_MISSED))
                .toList());
        long waitingCount = 0;
        if (!openStages.isEmpty()) {
            String waiting = " where lead.closedAt is null and lead.stageId = :firstStageId"
                    + " and (lead.expectedCloseDate is null or lead.expectedCloseDate >= :today)";
            UUID firstStageId = openStages.getFirst().id();
            waitingCount = entityManager
                    .createQuery("select count(lead) from Lead lead" + waiting, Long.class)
                    .setParameter("firstStageId", firstStageId)
                    .setParameter("today", today)
                    .getSingleResult();
            if (followUps.size() < FOLLOW_UPS) {
                entityManager
                        .createQuery(SELECT_ROW + FROM + waiting + " order by lead.createdAt, lead.id", LeadRow.class)
                        .setParameter("firstStageId", firstStageId)
                        .setParameter("today", today)
                        .setMaxResults(FOLLOW_UPS - followUps.size())
                        .getResultList()
                        .forEach(row ->
                                followUps.add(new LeadFollowUpResponse(toListItem(row), FollowUpReason.WAITING)));
            }
        }
        return new LeadSummaryResponse(
                openQuotesAmount,
                openQuotesCount,
                (BigDecimal) won[1],
                (Long) won[0],
                wonCount,
                lostCount,
                stages,
                lateCount + waitingCount,
                followUps);
    }

    private record Where(String text, Map<String, Object> parameters) {}

    private static Where where(LeadListFilter filter) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> parameters = new HashMap<>();
        filter.q().map(String::strip).filter(text -> !text.isEmpty()).ifPresent(text -> {
            String digits = text.replaceAll("\\D", "");
            String condition = "lower(lead.name) like :pattern escape '\\'"
                    + " or lower(lead.personName) like :pattern escape '\\'"
                    + " or lower(lead.companyName) like :pattern escape '\\'"
                    + " or lower(lead.email) like :pattern escape '\\'";
            if (digits.length() >= 3) {
                condition += " or cast(function('regexp_replace', lead.phone, '[^0-9]', '', 'g') as String)"
                        + " like :digits";
                parameters.put("digits", "%" + digits + "%");
            }
            conditions.add("(" + condition + ")");
            parameters.put("pattern", "%" + escapeLike(text.toLowerCase()) + "%");
        });
        filter.stageId().ifPresent(value -> {
            conditions.add("lead.stageId = :stageId");
            parameters.put("stageId", value);
        });
        filter.state()
                .ifPresent(value -> conditions.add(
                        value == LeadState.OPEN ? "lead.closedAt is null" : "lead.closedAt is not null"));
        filter.hasQuote().ifPresent(value -> conditions.add(value ? "lead.amount is not null" : "lead.amount is null"));
        filter.sourceId().ifPresent(value -> {
            conditions.add("lead.sourceId = :sourceId");
            parameters.put("sourceId", value);
        });
        filter.ownerId().ifPresent(value -> {
            conditions.add("lead.ownerId = :ownerId");
            parameters.put("ownerId", value);
        });
        filter.customerId().ifPresent(value -> {
            conditions.add("lead.customerId = :customerId");
            parameters.put("customerId", value);
        });
        filter.closedFrom().ifPresent(value -> {
            conditions.add("lead.closedAt >= :closedFrom");
            parameters.put("closedFrom", value);
        });
        String text = conditions.isEmpty() ? "" : " where " + String.join(" and ", conditions);
        return new Where(text, parameters);
    }

    /** Empty values sort last in both directions; the id breaks ties, so pages never overlap. */
    private static String orderBy(LeadSort sort, SortDirection direction) {
        String dir = direction == SortDirection.DESC ? " desc" : " asc";
        String tie = ", lead.id" + dir;
        return switch (sort) {
            case CREATED -> " order by lead.createdAt" + dir + tie;
            case NAME -> " order by lower(lead.name)" + dir + tie;
            case AMOUNT -> " order by lead.amount" + dir + " nulls last" + tie;
            case EXPECTED_CLOSE -> " order by lead.expectedCloseDate" + dir + " nulls last" + tie;
            case STAGE -> " order by stage.position" + dir + ", lead.createdAt desc" + tie;
        };
    }

    static LeadResponse toResponse(
            LeadRow row,
            Optional<LeadCustomerResponse> customer,
            Optional<LeadRefResponse> project,
            Optional<LeadComeback> comeback) {
        return new LeadResponse(
                row.id(),
                row.name(),
                customer,
                row.personName(),
                Optional.ofNullable(row.companyName()),
                Optional.ofNullable(row.jobTitle()),
                Optional.ofNullable(row.phone()),
                Optional.ofNullable(row.email()),
                stage(row),
                ref(row.enquiryTypeId(), row.enquiryTypeName()),
                Optional.ofNullable(row.description()),
                Optional.ofNullable(row.siteAddress()),
                Optional.ofNullable(row.wantedDate()),
                Optional.ofNullable(row.amount()),
                row.amount() != null,
                Optional.ofNullable(row.expectedCloseDate()),
                Optional.ofNullable(row.closedAt()),
                Optional.ofNullable(row.closedReason()),
                Optional.ofNullable(row.sourceId())
                        .map(id -> new LeadSourceLinkResponse(id, row.sourceName(), row.sourceThirdParty())),
                Optional.ofNullable(row.sourceDetail()),
                row.privacyNoticeStatus(),
                Optional.ofNullable(row.privacyNotifiedAt()),
                ref(row.ownerId(), row.ownerName()),
                ref(row.teamId(), row.teamName()),
                project,
                comeback,
                row.createdAt(),
                row.updatedAt(),
                row.version());
    }

    private static LeadListItemResponse toListItem(LeadRow row) {
        return new LeadListItemResponse(
                row.id(),
                row.name(),
                row.personName(),
                Optional.ofNullable(row.companyName()),
                Optional.ofNullable(row.phone()),
                Optional.ofNullable(row.email()),
                stage(row),
                ref(row.enquiryTypeId(), row.enquiryTypeName()),
                ref(row.sourceId(), row.sourceName()),
                Optional.ofNullable(row.amount()),
                row.amount() != null,
                Optional.ofNullable(row.expectedCloseDate()),
                ref(row.ownerId(), row.ownerName()),
                row.privacyNoticeStatus(),
                row.createdAt(),
                Optional.ofNullable(row.closedAt()),
                row.version());
    }

    private static LeadStageResponse stage(LeadRow row) {
        return new LeadStageResponse(
                row.stageId(), row.stageName(), row.stageColor(), outcome(row.stageOutcome()), row.stageNeedsQuote());
    }

    private static Optional<LeadOutcome> outcome(String value) {
        return Optional.ofNullable(value).map(LeadOutcome::valueOf);
    }

    /** A link whose row is not visible (e.g. a deleted team) has an id but no name, and is left out. */
    private static Optional<LeadRefResponse> ref(UUID id, String name) {
        return id == null || name == null ? Optional.empty() : Optional.of(new LeadRefResponse(id, name));
    }

    /** Makes % and _ in a search term match themselves. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
