package nz.co.fernwork.crm.delivery.spi;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * What the privacy requests (compliance module) need from the delivery tables: export the reviews of one customer
 * and physically delete them. Admins only, and a reviewed exception to the query filters (docs/architecture.md):
 * plain SQL that ignores the soft-delete condition and the access scope, with the tenant condition always there.
 * The secret of a review link is never exported. The purge runs before the sales purge, because a review points at
 * its project and customer.
 */
@Service
public class DeliveryPersonDataService {

    private static final List<String> HIDDEN_COLUMNS = List.of("tenant_id", "version", "token");

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;

    DeliveryPersonDataService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
    }

    /** The reviews of the customer, for the export. */
    @Transactional(readOnly = true)
    public List<ObjectNode> export(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        List<ObjectNode> rows = new ArrayList<>();
        for (String json : jdbcClient
                .sql("select to_jsonb(t)::text from reviews t where tenant_id = ? and customer_id = ? order by id")
                .params(tenantId, customerId)
                .query(String.class)
                .list()) {
            ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
            row.remove(HIDDEN_COLUMNS);
            rows.add(row);
        }
        for (String sql : List.of("""
                select to_jsonb(t)::text from project_checklists t
                where tenant_id = ? and project_id in (select id from projects where tenant_id = t.tenant_id and customer_id = ?)
                order by id
                """, """
                select to_jsonb(t)::text from project_checklist_items t
                where tenant_id = ? and checklist_id in (
                    select c.id from project_checklists c join projects p on p.tenant_id = c.tenant_id and p.id = c.project_id
                    where c.tenant_id = t.tenant_id and p.customer_id = ?)
                order by id
                """)) {
            for (String json : jdbcClient
                    .sql(sql)
                    .params(tenantId, customerId)
                    .query(String.class)
                    .list()) {
                ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
                row.remove(HIDDEN_COLUMNS);
                row.put(
                        "table",
                        sql.contains("project_checklist_items") ? "project_checklist_items" : "project_checklists");
                rows.add(row);
            }
        }
        return rows;
    }

    /** Deletes the reviews and checklists of the customer. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        jdbcClient
                .sql("delete from reviews where tenant_id = ? and customer_id = ?")
                .params(tenantId, customerId)
                .update();
        // The items first, then the checklists (they point at the signature file, which the activities purge deletes
        // later)
        jdbcClient.sql("""
                        delete from project_checklist_items where tenant_id = ? and checklist_id in (
                            select c.id from project_checklists c join projects p on p.tenant_id = c.tenant_id and p.id = c.project_id
                            where c.tenant_id = ? and p.customer_id = ?)
                        """).params(tenantId, tenantId, customerId).update();
        jdbcClient.sql("""
                        delete from project_checklists where tenant_id = ? and project_id in (
                            select id from projects where tenant_id = ? and customer_id = ?)
                        """).params(tenantId, tenantId, customerId).update();
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }
}
