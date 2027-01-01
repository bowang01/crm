package nz.co.fernwork.crm.inbox.message;

import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Finds where a mail address leads (docs/adr/0007-email-sms-and-inbox.md). The tenant is not known yet, so each
 * lookup is one plain-SQL query across tenants that returns ids and nothing else: the reviewed exception
 * "looking up a mail key" of docs/architecture.md. A business that is deleted or suspended, and the demo business
 * (docs/adr/0024), are not found.
 */
@Component
class InboundAddressLookup {

    private final JdbcClient jdbcClient;

    InboundAddressLookup(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** The message the CRM sent that this reply token belongs to. */
    record SentMessageTarget(
            UUID tenantId,
            UUID sentMessageId,
            String toAddress,
            /** Empty for a reply sent before its conversation had a record (docs/adr/0019). */
            Optional<UUID> customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            UUID ownerId,
            Optional<UUID> teamId) {}

    /** A platform source whose mail address received mail. */
    record SourceTarget(UUID tenantId, UUID sourceId) {}

    Optional<SentMessageTarget> byReplyToken(String token) {
        return jdbcClient
                .sql("""
                        select m.tenant_id, m.id, m.to_address, m.customer_id, m.lead_id, m.project_id, m.owner_id, m.team_id
                        from sent_messages m join tenants t on t.id = m.tenant_id
                        where m.reply_token = ? and m.deleted_at is null
                          and t.deleted_at is null and t.status <> 'SUSPENDED' and not t.demo
                        """)
                .param(token)
                .query((rs, row) -> new SentMessageTarget(
                        rs.getObject(1, UUID.class),
                        rs.getObject(2, UUID.class),
                        rs.getString(3),
                        Optional.ofNullable(rs.getObject(4, UUID.class)),
                        Optional.ofNullable(rs.getObject(5, UUID.class)),
                        Optional.ofNullable(rs.getObject(6, UUID.class)),
                        rs.getObject(7, UUID.class),
                        Optional.ofNullable(rs.getObject(8, UUID.class))))
                .optional();
    }

    Optional<UUID> tenantByInboxKey(String key) {
        return jdbcClient.sql("""
                        select s.tenant_id from tenant_settings s join tenants t on t.id = s.tenant_id
                        where s.inbox_key = ? and s.deleted_at is null
                          and t.deleted_at is null and t.status <> 'SUSPENDED' and not t.demo
                        """).param(key).query(UUID.class).optional();
    }

    Optional<SourceTarget> sourceByMailKey(String key) {
        return jdbcClient
                .sql("""
                        select s.tenant_id, s.id from lead_sources s join tenants t on t.id = s.tenant_id
                        where s.intake_mail_key = ? and s.is_active and s.deleted_at is null
                          and t.deleted_at is null and t.status <> 'SUSPENDED' and not t.demo
                        """)
                .param(key)
                .query((rs, row) -> new SourceTarget(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)))
                .optional();
    }
}
