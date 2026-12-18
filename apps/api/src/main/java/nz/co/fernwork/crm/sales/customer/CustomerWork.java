package nz.co.fernwork.crm.sales.customer;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The leads and projects of one customer, across all owners: the reviewed exception "deleting a customer"
 * of docs/architecture.md, because they can belong to colleagues. Plain SQL with the tenant and
 * soft-delete conditions; callers lock the customer first, so no lead or project is added meanwhile.
 * The lead and project models (Sprint 4 and 6) take these over when they exist.
 */
@Component
class CustomerWork {

    private final JdbcClient jdbcClient;

    CustomerWork(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** An open lead (its stage has no outcome) or an unfinished project (not completed). */
    boolean hasOpenWork(UUID tenantId, UUID customerId) {
        return jdbcClient
                .sql("""
                        select exists (
                            select 1 from leads lead
                            join lifecycle_stages stage on stage.tenant_id = lead.tenant_id and stage.id = lead.stage_id
                            where lead.tenant_id = ? and lead.customer_id = ? and lead.deleted_at is null
                              and stage.outcome is null
                        ) or exists (
                            select 1 from projects project
                            where project.tenant_id = ? and project.customer_id = ? and project.deleted_at is null
                              and project.completed_at is null
                        )
                        """)
                .params(tenantId, customerId, tenantId, customerId)
                .query(Boolean.class)
                .single();
    }

    /** Soft-deletes the (completed) projects of the customer with the customer's deletedAt. Closed leads stay. */
    void deleteProjects(UUID tenantId, UUID customerId, Instant deletedAt) {
        jdbcClient
                .sql("""
                        update projects set deleted_at = ?, updated_at = ?, version = version + 1
                        where tenant_id = ? and customer_id = ? and deleted_at is null
                        """)
                .params(Timestamp.from(deletedAt), Timestamp.from(deletedAt), tenantId, customerId)
                .update();
    }
}
