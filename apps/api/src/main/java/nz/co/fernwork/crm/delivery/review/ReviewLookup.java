package nz.co.fernwork.crm.delivery.review;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * The reviewed public lookup across tenants (docs/adr/0010-delivery-wrap-up.md, docs/architecture.md): the secret of a
 * review link finds the tenant and the review, and nothing else. Everything after it runs inside that tenant.
 */
@Component
class ReviewLookup {

    private final JdbcClient jdbcClient;

    ReviewLookup(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    Optional<Target> byToken(String token) {
        return jdbcClient
                .sql("""
                        select r.tenant_id, r.id
                        from reviews r join tenants t on t.id = r.tenant_id
                        where r.token = ? and r.deleted_at is null and t.deleted_at is null
                          and t.status <> 'SUSPENDED'
                        """)
                .param(token)
                .query((rs, row) -> new Target(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .optional();
    }

    record Target(UUID tenantId, UUID reviewId) {}
}
