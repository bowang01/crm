package nz.co.fernwork.crm.sales.customer;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Finds the known customer a new lead is for (docs/domain-model.md, "Customers"): the same email, case
 * ignored, or the same phone digits when one of the two has no email. Plain SQL with the tenant and
 * soft-delete conditions, across all owners: the reviewed exception "matching the person of a new lead" of
 * docs/architecture.md, because a person is one customer of the tenant, whoever owns it.
 */
@Component
class CustomerMatches {

    /** Fewer digits match too many numbers by chance. */
    static final int MIN_PHONE_DIGITS = 6;

    private final JdbcClient jdbcClient;

    CustomerMatches(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    Optional<UUID> find(UUID tenantId, Optional<String> email, Optional<String> phone) {
        if (email.isPresent()) {
            Optional<UUID> byEmail = jdbcClient
                    .sql("""
                            select id from customers
                            where tenant_id = ? and deleted_at is null and lower(email) = lower(?)
                            """)
                    .params(tenantId, email.get())
                    .query(UUID.class)
                    .optional();
            if (byEmail.isPresent()) {
                return byEmail;
            }
        }
        Optional<String> digits =
                phone.map(value -> value.replaceAll("\\D", "")).filter(value -> value.length() >= MIN_PHONE_DIGITS);
        if (digits.isEmpty()) {
            return Optional.empty();
        }
        // With an email, only customers without one can match by phone
        return jdbcClient
                .sql("""
                        select id from customers
                        where tenant_id = ? and deleted_at is null
                          and regexp_replace(phone, '\\D', '', 'g') = ?
                          and (email is null or ?)
                        order by created_at, id
                        limit 1
                        """)
                .params(tenantId, digits.get(), email.isEmpty())
                .query(UUID.class)
                .optional();
    }

    /** The name of a customer, whoever owns it; empty when it was deleted. */
    Optional<String> name(UUID tenantId, UUID customerId) {
        return jdbcClient
                .sql("select name from customers where tenant_id = ? and id = ? and deleted_at is null")
                .params(tenantId, customerId)
                .query(String.class)
                .optional();
    }
}
