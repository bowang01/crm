package nz.co.fernwork.crm.sales.quote;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The reviewed public lookup across tenants (docs/adr/0010-delivery-wrap-up.md, docs/architecture.md): the secret
 * of a customer link finds the tenant and the quote, and nothing else. Everything after it runs inside that tenant.
 */
@Component
class QuoteAnswerLookup {

    private final JdbcClient jdbcClient;

    QuoteAnswerLookup(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    Optional<Target> byToken(String token) {
        return jdbcClient
                .sql("""
                        select q.tenant_id, q.id
                        from quotes q join tenants t on t.id = q.tenant_id
                        where q.answer_token = ? and q.deleted_at is null and t.deleted_at is null
                          and t.status <> 'SUSPENDED'
                        """)
                .param(token)
                .query((rs, row) -> new Target(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .optional();
    }

    record Target(UUID tenantId, UUID quoteId) {}
}
