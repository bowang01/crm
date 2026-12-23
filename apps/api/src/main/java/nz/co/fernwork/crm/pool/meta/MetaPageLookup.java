package nz.co.fernwork.crm.pool.meta;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds the businesses that take the leads of a Facebook Page (docs/adr/0013-lead-ad-intake.md). The webhook knows
 * only the Page id, before any tenant is known, so this is one plain-SQL query across tenants: the reviewed exception
 * "looking up a Meta Page" of docs/architecture.md. It returns the tenant and the row id and nothing else; the lead is
 * then fetched and written inside that tenant by a job.
 */
@Component
class MetaPageLookup {

    private final JdbcClient jdbcClient;

    MetaPageLookup(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Usually one; several when more than one business connected the same Page. */
    @Transactional(readOnly = true)
    public List<PageRow> findTakingLeads(String pageId) {
        return jdbcClient
                .sql("""
                        select page.tenant_id, page.id
                        from meta_pages page
                        join tenants tenant on tenant.id = page.tenant_id
                        where page.page_id = ? and page.deleted_at is null
                          and (page.source_id is not null or page.instagram_source_id is not null)
                          and page.status = 'ACTIVE'
                          and tenant.deleted_at is null and tenant.status <> 'SUSPENDED'
                        """)
                .param(pageId)
                .query((rs, row) -> new PageRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .list();
    }

    record PageRow(UUID tenantId, UUID pageRowId) {}
}
