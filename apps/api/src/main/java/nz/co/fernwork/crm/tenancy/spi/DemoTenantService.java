package nz.co.fernwork.crm.tenancy.spi;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Whether a tenant is the public demo business (docs/adr/0024). Its email, SMS and campaigns are recorded as sent but
 * never handed to a provider, so a visitor cannot send anything to a real person. Background jobs ask with the tenant
 * id they carry, so this needs no bound tenant. The flag never changes after a tenant is made, so the answers are
 * kept in memory.
 */
@Service
public class DemoTenantService {

    private final JdbcClient jdbcClient;
    private final Map<UUID, Boolean> known = new ConcurrentHashMap<>();

    DemoTenantService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** True for the demo business; false for any other tenant and for an unknown id. */
    public boolean isDemo(UUID tenantId) {
        Boolean cached = known.get(tenantId);
        if (cached != null) {
            return cached;
        }
        // An unknown id is not kept, so a tenant made later is looked up again
        Optional<Boolean> found = load(tenantId);
        found.ifPresent(demo -> known.put(tenantId, demo));
        return found.orElse(false);
    }

    /** Plain SQL on tenants, a platform table without tenant_id. */
    private Optional<Boolean> load(UUID tenantId) {
        return jdbcClient
                .sql("select demo from tenants where id = ?")
                .param(tenantId)
                .query(Boolean.class)
                .optional();
    }
}
