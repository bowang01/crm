package nz.co.fernwork.crm.tenancy.demo;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes every row of the demo business, before it is made again (docs/adr/0024). A reviewed exception to soft
 * delete (docs/architecture.md): the demo's rows are invented, and visitors change them all day. The tenant row and
 * the users stay.
 *
 * <p>The tables are every table with a tenant_id column, read from the catalog, so a new table is included without
 * a change here. They are deleted in one statement of data-modifying CTEs: the foreign keys are checked when it
 * ends, when all rows are gone, so their order and the cycles between them (roles and memberships point at each
 * other) do not matter. Refused for any tenant that is not the demo.
 */
@Component
class DemoTenantPurge {

    private static final Pattern TABLE_NAME = Pattern.compile("[a-z_][a-z0-9_]*");

    private final JdbcClient jdbcClient;

    DemoTenantPurge(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Runs in the caller's transaction, which makes the business again before it commits. */
    @Transactional(propagation = Propagation.MANDATORY)
    void purge(UUID tenantId) {
        boolean demo = jdbcClient
                .sql("select demo from tenants where id = ? for update")
                .param(tenantId)
                .query(Boolean.class)
                .optional()
                .orElse(false);
        if (!demo) {
            throw new IllegalArgumentException("Only the demo business may be purged");
        }
        List<String> tables = jdbcClient.sql("""
                        select c.table_name from information_schema.columns c
                        join information_schema.tables t
                          on t.table_schema = c.table_schema and t.table_name = c.table_name
                        where c.table_schema = current_schema() and c.column_name = 'tenant_id'
                          and t.table_type = 'BASE TABLE'
                        order by c.table_name
                        """).query(String.class).list();
        jdbcClient.sql(statement(tables)).param("tenantId", tenantId).query().singleRow();
    }

    /** One statement that deletes the tenant's rows from every table; each name must be a plain table name. */
    static String statement(List<String> tables) {
        if (tables.isEmpty()) {
            throw new IllegalArgumentException("No tables to purge");
        }
        for (String table : tables) {
            if (!TABLE_NAME.matcher(table).matches()) {
                throw new IllegalArgumentException("Not a plain table name: " + table);
            }
        }
        String deletes = tables.stream()
                .map(table -> "d_" + table + " as (delete from " + table + " where tenant_id = :tenantId)")
                .collect(Collectors.joining(", "));
        return "with " + deletes + " select 1";
    }
}
