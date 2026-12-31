package nz.co.fernwork.crm.invoicing.spi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * What the privacy requests (compliance module) need from the invoicing tables: export the invoices and Xero
 * contact links of one customer and physically delete them. Admins only, and a reviewed exception to the query
 * filters (docs/architecture.md): plain SQL that ignores the soft-delete condition and the access scope, with the
 * tenant condition always there. The copies in Xero are not touched: accounting records are kept for seven
 * years, which the business has to handle in Xero. The purge runs before the activities and sales purges.
 */
@Service
public class InvoicePersonDataService {

    private static final List<String> HIDDEN_COLUMNS = List.of("tenant_id", "version");

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;

    InvoicePersonDataService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
    }

    /** The invoices and Xero contact links of the customer, for the export. */
    @Transactional(readOnly = true)
    public List<ObjectNode> export(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        List<ObjectNode> rows = new ArrayList<>();
        Map<String, String> ofCustomer = new LinkedHashMap<>();
        ofCustomer.put("invoices", "customer_id = ?");
        ofCustomer.put("xero_contacts", "customer_id = ?");
        ofCustomer.put(
                "invoice_payments",
                "exists (select 1 from invoices i where i.tenant_id = t.tenant_id and i.id = t.invoice_id"
                        + " and i.customer_id = ?)");
        for (String table : ofCustomer.keySet()) {
            for (String json : jdbcClient
                    .sql("select to_jsonb(t)::text from " + table + " t where tenant_id = ? and "
                            + ofCustomer.get(table) + " order by id")
                    .params(tenantId, customerId)
                    .query(String.class)
                    .list()) {
                ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
                row.remove(HIDDEN_COLUMNS);
                row.put("table", table);
                rows.add(row);
            }
        }
        return rows;
    }

    /**
     * Deletes the invoices and Xero contact links of the customer. An issued invoice made in the CRM is the only
     * original of a tax record that has to be kept for seven years, so it stays, with what was printed on it, and only
     * loses its links to the customer, project and quote. After this only admins find it.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        // Waits for an approval that is under way, so the invoice it issues is seen below and kept
        jdbcClient
                .sql("select id from invoices where tenant_id = ? and customer_id = ? order by id for update")
                .params(tenantId, customerId)
                .query(UUID.class)
                .list();
        jdbcClient.sql("""
                        update invoices set customer_id = null, project_id = null, quote_id = null,
                               updated_at = now(), version = version + 1
                        where tenant_id = ? and customer_id = ? and source = 'CRM'
                          and status in ('AUTHORISED', 'PAID', 'VOIDED')
                        """).params(tenantId, customerId).update();
        for (String table : List.of("invoices", "xero_contacts")) {
            jdbcClient
                    .sql("delete from " + table + " where tenant_id = ? and customer_id = ?")
                    .params(tenantId, customerId)
                    .update();
        }
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }
}
