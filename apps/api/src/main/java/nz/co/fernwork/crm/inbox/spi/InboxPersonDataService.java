package nz.co.fernwork.crm.inbox.spi;

import java.sql.Timestamp;
import java.time.Clock;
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
 * What the privacy requests (compliance module) need from the inbox: the received mail of one person, found by
 * the sender's email (case ignored), by having been saved to one of the customer's records, or by being in a
 * conversation with the person. Admins only, and a
 * reviewed exception to the query filters (docs/architecture.md): plain SQL that ignores the soft-delete
 * condition, with the tenant condition always there. The purge runs before the messaging and activities
 * purges, because a received message points at its activity and at the message it answers.
 */
@Service
public class InboxPersonDataService {

    private static final List<String> HIDDEN_COLUMNS = List.of("tenant_id", "version");

    /**
     * Mail in a conversation of the person: on the customer's records, or with their address outside. Platform mail
     * comes from the platform's address, so only its conversation (the Reply-To address) names the person.
     */
    private static final String CONVERSATION_OF_PERSON = " or conversation_id in (select id from conversations"
            + " where tenant_id = ? and (customer_id = ? or lower(outside_email) = any (?)))";

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;
    private final Clock clock;

    InboxPersonDataService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The received mail of the person, for the export. */
    @Transactional(readOnly = true)
    public List<ObjectNode> export(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        List<ObjectNode> rows = new ArrayList<>();
        for (String json : jdbcClient
                .sql("select to_jsonb(t)::text from inbox_messages t where tenant_id = ?"
                        + " and (lower(from_email) = any (?) or customer_id = ?"
                        + " or reply_to_sent_id in (select id from sent_messages where tenant_id = ? and customer_id = ?)"
                        + CONVERSATION_OF_PERSON
                        + ") order by id")
                .params(
                        tenantId,
                        emails.toArray(new String[0]),
                        customerId,
                        tenantId,
                        customerId,
                        tenantId,
                        customerId,
                        emails.toArray(new String[0]))
                .query(String.class)
                .list()) {
            ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
            row.remove(HIDDEN_COLUMNS);
            rows.add(row);
        }
        return rows;
    }

    /** Replaces the old emails of the sender on received mail with the new one. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void correct(Set<String> oldEmails, String newEmail) {
        UUID tenantId = requireAdmin().tenantId();
        if (oldEmails.isEmpty()) {
            return;
        }
        jdbcClient
                .sql("update inbox_messages set from_email = ?, updated_at = ?, version = version + 1"
                        + " where tenant_id = ? and lower(from_email) = any (?)")
                .params(newEmail, Timestamp.from(clock.instant()), tenantId, oldEmails.toArray(new String[0]))
                .update();
    }

    /** Deletes the received mail of the person. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId, Set<String> emails) {
        UUID tenantId = requireAdmin().tenantId();
        jdbcClient
                .sql(
                        "delete from inbox_messages where tenant_id = ? and (lower(from_email) = any (?) or customer_id = ?"
                                + " or reply_to_sent_id in (select id from sent_messages where tenant_id = ? and customer_id = ?)"
                                + CONVERSATION_OF_PERSON
                                + ")")
                .params(
                        tenantId,
                        emails.toArray(new String[0]),
                        customerId,
                        tenantId,
                        customerId,
                        tenantId,
                        customerId,
                        emails.toArray(new String[0]))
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
