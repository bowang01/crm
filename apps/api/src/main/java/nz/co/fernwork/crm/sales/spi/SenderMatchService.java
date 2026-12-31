package nz.co.fernwork.crm.sales.spi;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who an email address belongs to, for the inbox (docs/adr/0007-email-sms-and-inbox.md): the customer with that
 * email and the leads and projects of that person, whoever owns them, with their owner and team so the caller can
 * decide which of them the member may open. Plain SQL with the tenant and soft-delete conditions; the reviewed
 * exception "matching the person" of docs/architecture.md.
 */
@Service
public class SenderMatchService {

    private static final int LIMIT = 20;

    private final JdbcClient jdbcClient;
    private final CurrentUser currentUser;

    SenderMatchService(JdbcClient jdbcClient, CurrentUser currentUser) {
        this.jdbcClient = jdbcClient;
        this.currentUser = currentUser;
    }

    /** A record the address is tied to, with who may open it. */
    public record MatchedRecord(UUID id, String name, boolean closed, Optional<UUID> ownerId, Optional<UUID> teamId) {}

    /** The customer (when one has the email) and the leads and projects of the person. */
    public record SenderMatch(
            Optional<MatchedRecord> customer, List<MatchedRecord> leads, List<MatchedRecord> projects) {

        public boolean known() {
            return customer.isPresent() || !leads.isEmpty();
        }
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public SenderMatch find(String email) {
        UUID tenantId = currentUser.requireMember().tenantId();
        Optional<MatchedRecord> customer = jdbcClient
                .sql("""
                        select id, name, owner_id, team_id from customers
                        where tenant_id = ? and deleted_at is null and lower(email) = lower(?)
                        order by created_at, id limit 1
                        """)
                .params(tenantId, email)
                .query((rs, row) -> new MatchedRecord(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        false,
                        Optional.ofNullable(rs.getObject(3, UUID.class)),
                        Optional.ofNullable(rs.getObject(4, UUID.class))))
                .optional();
        UUID customerId = customer.map(MatchedRecord::id).orElse(null);
        List<MatchedRecord> leads = jdbcClient
                .sql("""
                        select id, name, closed_at is not null, owner_id, team_id from leads
                        where tenant_id = ? and deleted_at is null and (lower(email) = lower(?) or customer_id = ?)
                        order by (closed_at is not null), created_at desc, id limit ?
                        """)
                .params(tenantId, email, customerId, LIMIT)
                .query(SenderMatchService::record)
                .list();
        List<MatchedRecord> projects = customerId == null
                ? List.of()
                : jdbcClient
                        .sql("""
                                select id, name, completed_at is not null, owner_id, team_id from projects
                                where tenant_id = ? and deleted_at is null and customer_id = ?
                                order by (completed_at is not null), created_at desc, id limit ?
                                """)
                        .params(tenantId, customerId, LIMIT)
                        .query(SenderMatchService::record)
                        .list();
        return new SenderMatch(customer, leads, projects);
    }

    private static MatchedRecord record(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new MatchedRecord(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getBoolean(3),
                Optional.ofNullable(rs.getObject(4, UUID.class)),
                Optional.ofNullable(rs.getObject(5, UUID.class)));
    }
}
