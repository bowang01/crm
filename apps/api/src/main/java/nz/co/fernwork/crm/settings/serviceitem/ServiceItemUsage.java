package nz.co.fernwork.crm.settings.serviceitem;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Standard quote lines and quote lines per service. Plain SQL with the tenant condition, across all
 * owners: the reviewed exception "checking whether a service is in use" of docs/architecture.md. Writes
 * that link a line to it must lock its row for share first ("Settings rows in use").
 */
@Component
class ServiceItemUsage {

    private final JdbcClient jdbcClient;

    ServiceItemUsage(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Lines per id, for the given ids only. */
    Map<UUID, Long> countLines(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, Long> counts = new HashMap<>();
        if (ids.isEmpty()) {
            return counts;
        }
        UUID[] array = ids.toArray(UUID[]::new);
        jdbcClient
                .sql("""
                        select service_id, count(*) from (
                            select service_id from quote_package_lines where tenant_id = ? and deleted_at is null and service_id = any(?)
                            union all
                            select service_id from quote_lines where tenant_id = ? and deleted_at is null and service_id = any(?)
                        ) used
                        group by service_id
                        """)
                .params(tenantId, array, tenantId, array)
                .query((rs, row) -> counts.put(rs.getObject(1, UUID.class), rs.getLong(2)))
                .list();
        return counts;
    }
}
