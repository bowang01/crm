package nz.co.fernwork.crm.campaigns.segment;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.AccessScope;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Who a segment rule picks. Plain SQL over the sales tables, read only, because a background job asks the same
 * question for a campaign owner who is not signed in: so the tenant, soft-delete and access-scope conditions are
 * written here. Projects and leads count whoever owns them; only the customer must be one the viewer may open.
 */
@Component
class SegmentAudienceQueries {

    private final JdbcClient jdbcClient;

    SegmentAudienceQueries(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Whose view of the customers: a member's tenant, scope and team. */
    record Viewer(UUID tenantId, AccessScope scope, UUID userId, UUID teamId) {}

    /** How many match, and of those who can be sent marketing email and why the others cannot. */
    record Counts(long matched, long receiving, long unsubscribed, long notAsked, long noAddress) {}

    /** The WHERE clause of the matching customers, alias c, with its named parameters. */
    private record Condition(String sql, Map<String, Object> parameters) {}

    record Recipient(UUID customerId, String address, Optional<Instant> anchorAt) {}

    private static final String LAST_COMPLETION = "(select max(p.completed_at) from projects p"
            + " where p.tenant_id = :tenantId and p.customer_id = c.id and p.deleted_at is null)";

    List<Recipient> recipients(UUID campaignId, SegmentRule rule, Viewer viewer, LocalDate today, ZoneId zone) {
        Condition condition = condition(rule, viewer, today, zone);
        String anchor = anchor(rule);
        return jdbcClient
                .sql("""
                select c.id, c.email, """ + " " + anchor + " as anchor_at from customers c where "
                        + condition.sql() + " and c.email_consent = 'SUBSCRIBED' and c.email is not null"
                        + " and not " + previousEvent(rule)
                        + " order by c.id")
                .params(condition.parameters())
                .param("campaignId", campaignId)
                .query((rs, row) -> new Recipient(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        Optional.ofNullable(rs.getTimestamp(3)).map(Timestamp::toInstant)))
                .list();
    }

    long previouslyReached(UUID campaignId, SegmentRule rule, Viewer viewer, LocalDate date, ZoneId zone) {
        if (rule.completed() == null && rule.since() == null) {
            return 0;
        }
        Condition condition = condition(rule, viewer, date, zone);
        return jdbcClient
                .sql("select count(*) from customers c where " + condition.sql()
                        + " and c.email_consent = 'SUBSCRIBED' and c.email is not null and " + previousEvent(rule))
                .params(condition.parameters())
                .param("campaignId", campaignId)
                .query(Long.class)
                .single();
    }

    private static String previousEvent(SegmentRule rule) {
        return rule.completed() == null && rule.since() == null ? "false" : """
                exists (select 1 from campaign_recipients r
                       where r.tenant_id = :tenantId and r.campaign_id = :campaignId
                         and r.customer_id = c.id and r.anchor_at = """ + " " + anchor(rule) + ")";
    }

    private static String anchor(SegmentRule rule) {
        return rule.completed() != null ? LAST_COMPLETION : rule.since() != null ? "c.created_at" : "null::timestamptz";
    }

    Counts count(SegmentRule rule, Viewer viewer, LocalDate today, ZoneId zone) {
        Condition condition = condition(rule, viewer, today, zone);
        return jdbcClient
                .sql("""
                        select count(*),
                            count(*) filter (where c.email_consent = 'SUBSCRIBED' and c.email is not null),
                            count(*) filter (where c.email_consent = 'UNSUBSCRIBED'),
                            count(*) filter (where c.email_consent is null),
                            count(*) filter (where c.email_consent = 'SUBSCRIBED' and c.email is null)
                        from customers c
                        where """ + " " + condition.sql())
                .params(condition.parameters())
                .query((rs, row) ->
                        new Counts(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5)))
                .single();
    }

    private static Condition condition(SegmentRule rule, Viewer viewer, LocalDate today, ZoneId zone) {
        List<String> conditions = new ArrayList<>();
        Map<String, Object> parameters = new HashMap<>();
        conditions.add("c.tenant_id = :tenantId and c.deleted_at is null");
        parameters.put("tenantId", viewer.tenantId());
        if (viewer.scope() != AccessScope.ALL) {
            // Own and team records, and customers without an owner, as the scope filter does (docs/architecture.md)
            String team =
                    viewer.scope() == AccessScope.TEAM && viewer.teamId() != null ? " or c.team_id = :teamId" : "";
            conditions.add("(c.owner_id is null or c.owner_id = :userId" + team + ")");
            parameters.put("userId", viewer.userId());
            if (!team.isEmpty()) {
                parameters.put("teamId", viewer.teamId());
            }
        }
        String project = "select 1 from projects p where p.tenant_id = :tenantId and p.customer_id = c.id"
                + " and p.deleted_at is null";
        if (rule.who() == SegmentWho.CUSTOMERS) {
            conditions.add("exists (" + project + ")");
        } else if (rule.who() == SegmentWho.ENQUIRIES) {
            conditions.add("not exists (" + project + ")");
        }
        if (rule.stageId() != null) {
            conditions.add("c.stage_id = :stageId");
            parameters.put("stageId", rule.stageId());
        }
        if (rule.completed() != null) {
            // The last completed project of the customer falls in the period
            conditions.add(within(LAST_COMPLETION, "completed", rule.completed().range(today, zone), parameters));
        }
        if (rule.since() != null) {
            conditions.add(within("c.created_at", "since", rule.since().range(today, zone), parameters));
        }
        if (rule.sourceId() != null) {
            conditions.add("c.source_id = :sourceId");
            parameters.put("sourceId", rule.sourceId());
        }
        if (rule.enquiryTypeId() != null) {
            conditions.add("(exists (" + project + " and p.enquiry_type_id = :enquiryTypeId)"
                    + " or exists (select 1 from leads l where l.tenant_id = :tenantId and l.customer_id = c.id"
                    + " and l.deleted_at is null and l.enquiry_type_id = :enquiryTypeId))");
            parameters.put("enquiryTypeId", rule.enquiryTypeId());
        }
        if (rule.city() != null) {
            conditions.add("lower(c.city) = lower(:city)");
            parameters.put("city", rule.city());
        }
        return new Condition(String.join(" and ", conditions), parameters);
    }

    private static String within(
            String column, String name, SegmentPeriod.Range range, Map<String, Object> parameters) {
        parameters.put(name + "Until", Timestamp.from(range.until()));
        String condition = column + " < :" + name + "Until";
        if (range.from().isEmpty()) {
            return condition;
        }
        parameters.put(name + "From", Timestamp.from(range.from().get()));
        return condition + " and " + column + " >= :" + name + "From";
    }
}
