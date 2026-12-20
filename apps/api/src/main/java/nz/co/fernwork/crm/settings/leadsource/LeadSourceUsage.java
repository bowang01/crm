package nz.co.fernwork.crm.settings.leadsource;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Customers and leads per source. Plain SQL with the tenant condition, across all owners: the
 * reviewed exception "checking whether a lead source is in use" of docs/architecture.md. Writes that
 * link a record to it must lock its row for share first ("Settings rows in use").
 */
@Component
class LeadSourceUsage {

    private final JdbcClient jdbcClient;

    LeadSourceUsage(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Records per id, for the given ids only. */
    Map<UUID, Long> countRecords(UUID tenantId, Collection<UUID> ids) {
        Map<UUID, Long> counts = new HashMap<>();
        if (ids.isEmpty()) {
            return counts;
        }
        UUID[] array = ids.toArray(UUID[]::new);
        jdbcClient
                .sql("""
                        select source_id, count(*) from (
                            select source_id from customers where tenant_id = ? and deleted_at is null and source_id = any(?)
                            union all
                            select source_id from leads where tenant_id = ? and deleted_at is null and source_id = any(?)
                            union all
                            select source_id from pool_enquiries where tenant_id = ? and source_id = any(?)
                        ) used
                        group by source_id
                        """)
                .params(tenantId, array, tenantId, array, tenantId, array)
                .query((rs, row) -> counts.put(rs.getObject(1, UUID.class), rs.getLong(2)))
                .list();
        return counts;
    }
}
