package nz.co.fernwork.crm.invoicing.connection;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds the businesses that connected a Xero organisation (docs/adr/0015). The webhook knows only the organisation
 * id, before any tenant is known, so this is one plain-SQL query across tenants: the reviewed exception "looking up
 * a Xero organisation" of docs/architecture.md. It returns tenant ids and nothing else; each business is then synced
 * inside its tenant by a job.
 */
@Component
public class XeroOrganisationLookup {

    private final JdbcClient jdbcClient;

    XeroOrganisationLookup(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Usually one; several when more than one business connected the same organisation. */
    @Transactional(readOnly = true)
    public List<UUID> findTenants(String xeroTenantId) {
        return jdbcClient.sql("""
                        select connection.tenant_id
                        from xero_connections connection
                        join tenants tenant on tenant.id = connection.tenant_id
                        where connection.xero_tenant_id = ? and connection.deleted_at is null
                          and connection.status = 'ACTIVE'
                          and tenant.deleted_at is null and tenant.status <> 'SUSPENDED'
                        """).param(xeroTenantId).query(UUID.class).list();
    }
}
