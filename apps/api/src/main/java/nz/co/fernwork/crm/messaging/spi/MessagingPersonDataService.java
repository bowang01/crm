package nz.co.fernwork.crm.messaging.spi;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.StoredFileService;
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
    private final StoredFileService storedFileService;

    MessagingPersonDataService(
            JdbcClient jdbcClient,
            JsonMapper jsonMapper,
            CurrentUser currentUser,
            StoredFileService storedFileService) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.storedFileService = storedFileService;
    }

    /**
     * The messages sent from the customer's records, and the replies to one of the person's emails sent before
     * their conversation had a record (docs/adr/0019), for the export, each with the names of its files.
     */
    @Transactional(readOnly = true)
    public List<ObjectNode> export(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        List<ObjectNode> rows = new ArrayList<>();
        for (String json : jdbcClient
                .sql("""
                        select (to_jsonb(t) || jsonb_build_object('attachments', coalesce(
                            (select jsonb_agg(jsonb_build_object('fileName', a.file_name, 'contentType', a.content_type,
                                                                 'sizeBytes', a.size_bytes) order by a.id)
                             from message_attachments a where a.tenant_id = t.tenant_id and a.sent_message_id = t.id),
                            '[]'::jsonb)))::text
                        from sent_messages t where t.tenant_id = ?
                          and (t.customer_id = ? or (t.customer_id is null and (lower(t.to_address) = any (?)
                               or t.conversation_id in (select c.id from conversations c where c.tenant_id = ?
                                   and (c.customer_id = ? or lower(c.outside_email) = any (?))))))
                        order by t.id
                        """)
                .params(unlinkedParams(tenantId, customerId, emails))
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
     * Deletes the messages sent from the customer's records and the replies to the person's emails that have no
     * record yet, then the person's conversations that no message
     * points at any more. Runs after the inbox purge, which deletes the received mail.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        // The files of the messages first (they point at them); their content goes once the purge has committed
        List<String> keys = jdbcClient
                .sql("""
                        delete from message_attachments a using sent_messages s
                        where a.tenant_id = ? and s.tenant_id = a.tenant_id and a.sent_message_id = s.id
                          and (s.customer_id = ? or (s.customer_id is null and (lower(s.to_address) = any (?)
                               or s.conversation_id in (select c.id from conversations c where c.tenant_id = ?
                                   and (c.customer_id = ? or lower(c.outside_email) = any (?))))))
                        returning a.storage_key
                        """)
                .params(unlinkedParams(tenantId, customerId, emails))
                .query(String.class)
                .list();
        keys.forEach(storedFileService::deleteAfterCommit);
        jdbcClient.sql("""
                        delete from sent_messages where tenant_id = ?
                          and (customer_id = ? or (customer_id is null and (lower(to_address) = any (?)
                               or conversation_id in (select c.id from conversations c where c.tenant_id = ?
                                   and (c.customer_id = ? or lower(c.outside_email) = any (?))))))
                        """).params(unlinkedParams(tenantId, customerId, emails)).update();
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

    /**
     * The values of "tenant_id = ? and (customer_id = ? or a reply without a record to the person)": found by the
     * address it went to, or by its conversation with the person, so a corrected email still finds it.
     */
    private static Object[] unlinkedParams(UUID tenantId, UUID customerId, Set<String> emails) {
        String[] addresses = emails.toArray(new String[0]);
        return new Object[] {tenantId, customerId, addresses, tenantId, customerId, addresses};
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }
}
