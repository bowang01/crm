package nz.co.fernwork.crm.sales.lead;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Works out the {@link LeadComeback} label of a lead from the earlier closed leads of its customer, across
 * all owners: the reviewed exception "labels of a lead" of docs/architecture.md, because the earlier leads
 * can belong to colleagues. Plain SQL with the tenant and soft-delete conditions; it reads counts only.
 */
@Component
class LeadComebacks {

    private final JdbcClient jdbcClient;

    LeadComebacks(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** The label of the lead, when it has one and the tenant shows it. */
    Optional<LeadComeback> of(
            UUID tenantId,
            UUID leadId,
            UUID customerId,
            Instant createdAt,
            boolean showReturned,
            boolean showResurrected) {
        if (!showReturned && !showResurrected) {
            return Optional.empty();
        }
        Counts counts = jdbcClient
                .sql("""
                        select
                            count(*) filter (where stage.outcome = 'WON') as won,
                            count(*) filter (where stage.outcome = 'WON' and exists (
                                select 1 from projects project
                                where project.tenant_id = lead.tenant_id and project.lead_id = lead.id
                                  and project.deleted_at is null and project.completed_at is null
                            )) as unfinished,
                            count(*) filter (where stage.outcome = 'LOST') as lost
                        from leads lead
                        join lifecycle_stages stage on stage.tenant_id = lead.tenant_id and stage.id = lead.stage_id
                        where lead.tenant_id = ? and lead.customer_id = ? and lead.id <> ?
                          and lead.deleted_at is null and lead.closed_at is not null and lead.closed_at < ?
                        """)
                .params(tenantId, customerId, leadId, createdAt.atOffset(ZoneOffset.UTC))
                .query((row, index) -> new Counts(row.getLong("won"), row.getLong("unfinished"), row.getLong("lost")))
                .single();
        if (counts.won() > 0) {
            return showReturned && counts.unfinished() == 0 ? Optional.of(LeadComeback.RETURNED) : Optional.empty();
        }
        return showResurrected && counts.lost() > 0 ? Optional.of(LeadComeback.RESURRECTED) : Optional.empty();
    }

    private record Counts(long won, long unfinished, long lost) {}
}
