package nz.co.fernwork.crm.messaging.spi;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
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
 * What the privacy requests (compliance module) need from the messaging tables: export the messages sent to
 * one customer and physically delete them. Admins only, and a reviewed exception to the query filters
 * (docs/architecture.md): plain SQL that ignores the soft-delete condition and the access scope, with the
 * tenant condition always there. The purge runs before the activities purge, because a sent message points at
 * its activity.
 */
@Service
public class MessagingPersonDataService {

    private static final List<String> HIDDEN_COLUMNS = List.of("tenant_id", "version", "reply_token");

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;

    MessagingPersonDataService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
    }

    /** The messages sent from the customer's records, for the export. */
    @Transactional(readOnly = true)
    public List<ObjectNode> export(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        List<ObjectNode> rows = new ArrayList<>();
        for (String json : jdbcClient
                .sql(
                        "select to_jsonb(t)::text from sent_messages t where tenant_id = ? and customer_id = ? order by id")
                .params(tenantId, customerId)
                .query(String.class)
                .list()) {
            ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
            row.remove(HIDDEN_COLUMNS);
            rows.add(row);
        }
        return rows;
    }

    /** The conversations on the customer's records or with one of the person's emails, for the export. */
    @Transactional(readOnly = true)
    public List<ObjectNode> exportConversations(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        List<ObjectNode> rows = new ArrayList<>();
        for (String json : jdbcClient
                .sql("select to_jsonb(t)::text from conversations t where tenant_id = ?"
                        + " and (customer_id = ? or lower(outside_email) = any (?)) order by id")
                .params(tenantId, customerId, emails.toArray(new String[0]))
                .query(String.class)
                .list()) {
            ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
            row.remove(HIDDEN_COLUMNS);
            rows.add(row);
        }
        return rows;
    }

    /** Replaces the old emails of the person on their conversations with the new one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void correct(Set<String> oldEmails, String newEmail) {
        UUID tenantId = requireAdmin().tenantId();
        if (oldEmails.isEmpty()) {
            return;
        }
        jdbcClient
                .sql("update conversations set outside_email = ?, updated_at = now(), version = version + 1"
                        + " where tenant_id = ? and lower(outside_email) = any (?)")
                .params(newEmail, tenantId, oldEmails.toArray(new String[0]))
                .update();
    }

    /**
     * Deletes the messages sent from the customer's records, then the person's conversations that no message
     * points at any more. Runs after the inbox purge, which deletes the received mail.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        jdbcClient
                .sql("delete from sent_messages where tenant_id = ? and customer_id = ?")
                .params(tenantId, customerId)
                .update();
        jdbcClient
                .sql("""
                        delete from conversations c
                        where c.tenant_id = ? and (c.customer_id = ? or lower(c.outside_email) = any (?))
                          and not exists (select 1 from inbox_messages i
                                          where i.tenant_id = c.tenant_id and i.conversation_id = c.id)
                          and not exists (select 1 from sent_messages s
                                          where s.tenant_id = c.tenant_id and s.conversation_id = c.id)
                        """)
                .params(tenantId, customerId, emails.toArray(new String[0]))
                .update();
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }
}
