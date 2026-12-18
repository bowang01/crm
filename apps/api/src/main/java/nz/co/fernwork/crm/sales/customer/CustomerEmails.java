package nz.co.fernwork.crm.sales.customer;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Whether another customer of the tenant already uses an email. Plain SQL with the tenant and soft-delete
 * conditions, across all owners: the reviewed exception "checking for a duplicate email" of
 * docs/architecture.md, because the email is unique in the tenant, not in the scope. The unique index
 * ux_customers_email catches a duplicate written at the same time.
 */
@Component
class CustomerEmails {

    /** Never the id of a customer. */
    private static final UUID NOBODY = new UUID(0L, 0L);

    private final JdbcClient jdbcClient;

    CustomerEmails(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    boolean isTaken(UUID tenantId, String email, Optional<UUID> exceptCustomerId) {
        return jdbcClient
                .sql("""
                        select exists (
                            select 1 from customers
                            where tenant_id = ? and deleted_at is null and lower(email) = lower(?)
                              and id <> ?
                        )
                        """)
                .params(tenantId, email, exceptCustomerId.orElse(NOBODY))
                .query(Boolean.class)
                .single();
    }
}
