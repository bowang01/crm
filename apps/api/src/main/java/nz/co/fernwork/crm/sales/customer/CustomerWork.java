package nz.co.fernwork.crm.sales.customer;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The projects of one customer, across all owners: the reviewed exception "deleting a customer" of
 * docs/architecture.md, because they can belong to colleagues. Plain SQL with the tenant and soft-delete
 * conditions; callers lock the customer first, so no project is added meanwhile. The project model
 * (Sprint 6) takes this over; the leads are in sales.lead.CustomerLeadsService.
 */
@Component
class CustomerWork {

    private final JdbcClient jdbcClient;

    CustomerWork(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** A project that is not completed. */
    boolean hasUnfinishedProjects(UUID tenantId, UUID customerId) {
        return jdbcClient
                .sql("""
                        select exists (
                            select 1 from projects project
                            where project.tenant_id = ? and project.customer_id = ? and project.deleted_at is null
                              and project.completed_at is null
                        )
                        """)
                .params(tenantId, customerId)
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
