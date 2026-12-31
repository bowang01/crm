package nz.co.fernwork.crm.campaigns.campaign;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** The reviewed public lookup returns only IDs. All recipient work uses the resolved tenant. */
@Component
class CampaignRecipientLookup {
    private final JdbcClient jdbcClient;

    CampaignRecipientLookup(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    Optional<Target> byToken(UUID token) {
        return lookup("r.unsubscribe_token = ?", token.toString());
    }

    Optional<Target> byRecipientId(UUID id) {
        return lookup("r.id = ?", id);
    }

    private Optional<Target> lookup(String condition, Object value) {
        return jdbcClient
                .sql("""
                select r.tenant_id, r.id, r.customer_id
                from campaign_recipients r join tenants t on t.id = r.tenant_id
                where r.attempted_at is not null and r.deleted_at is null and t.deleted_at is null and
                """ + " " + condition)
                .param(value)
                .query((rs, row) -> new Target(
                        rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)))
                .optional();
    }

    record Target(UUID tenantId, UUID recipientId, UUID customerId) {}
}
