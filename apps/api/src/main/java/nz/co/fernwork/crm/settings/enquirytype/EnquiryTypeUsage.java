package nz.co.fernwork.crm.settings.enquirytype;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Customers, leads and projects per enquiry type. Plain SQL with the tenant condition, across all owners: the
 * reviewed exception "checking whether an enquiry type is in use" of docs/architecture.md. Writes that
 * link a record to it must lock its row for share first ("Settings rows in use").
 */
@Component
class EnquiryTypeUsage {

    private final JdbcClient jdbcClient;

    EnquiryTypeUsage(JdbcClient jdbcClient) {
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
                        select enquiry_type_id, count(*) from (
                            select enquiry_type_id from customers where tenant_id = ? and deleted_at is null and enquiry_type_id = any(?)
                            union all
                            select enquiry_type_id from leads where tenant_id = ? and deleted_at is null and enquiry_type_id = any(?)
                            union all
                            select enquiry_type_id from projects where tenant_id = ? and deleted_at is null and enquiry_type_id = any(?)
                            union all
                            select enquiry_type_id from pool_enquiries where tenant_id = ? and enquiry_type_id = any(?)
                        ) used
                        group by enquiry_type_id
                        """)
                .params(tenantId, array, tenantId, array, tenantId, array, tenantId, array)
                .query((rs, row) -> counts.put(rs.getObject(1, UUID.class), rs.getLong(2)))
                .list();
        return counts;
    }
}
