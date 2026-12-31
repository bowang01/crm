package nz.co.fernwork.crm.settings.spi;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds the lead source behind the key of an intake address (docs/adr/0006-pool-intake.md). The key is
 * looked up before the tenant is known, so this is one plain-SQL query across tenants: the reviewed
 * exception "looking up an intake key" of docs/architecture.md. It returns the tenant and the source id and
 * nothing else; the enquiry itself is written inside that tenant.
 */
@Service
public class LeadSourceIntakeService {

    private final JdbcClient jdbcClient;

    LeadSourceIntakeService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /**
     * Empty when no shown, not deleted source of a tenant in good standing has this key. A hidden source,
     * a deleted one and a wrong key look the same to the caller.
     */
    @Transactional(readOnly = true)
    public Optional<IntakeSource> findByKey(String key) {
        return jdbcClient
                .sql("""
                        select source.tenant_id, source.id
                        from lead_sources source
                        join tenants tenant on tenant.id = source.tenant_id
                        where source.intake_key = ? and source.is_active and source.deleted_at is null
                          and tenant.deleted_at is null and tenant.status <> 'SUSPENDED'
                        """)
                .param(key)
                .query((rs, row) -> new IntakeSource(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .optional();
    }

    /** The tenant and the source an intake key belongs to. */
    public record IntakeSource(UUID tenantId, UUID sourceId) {}
}
