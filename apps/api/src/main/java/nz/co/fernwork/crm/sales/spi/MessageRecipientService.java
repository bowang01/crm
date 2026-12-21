package nz.co.fernwork.crm.sales.spi;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Who a message from a record goes to: the person's name, email and phone, and the record's name and amount
 * for the words of a template (docs/adr/0007-email-sms-and-inbox.md). Plain SQL with the tenant condition: the
 * caller opened the record through {@link WorkRecordService}, and a lead or project may belong to a customer
 * whose own record the member cannot open.
 */
@Service
public class MessageRecipientService {

    private final JdbcClient jdbcClient;
    private final CurrentUser currentUser;

    MessageRecipientService(JdbcClient jdbcClient, CurrentUser currentUser) {
        this.jdbcClient = jdbcClient;
        this.currentUser = currentUser;
    }

    /** The person and the record of a message. Email and phone are empty when the record has none. */
    public record Recipient(
            String personName,
            Optional<String> email,
            Optional<String> phone,
            Optional<String> recordName,
            Optional<BigDecimal> amount) {}

    /** For a record the member opened. A lead's own email and phone come first, then the customer's. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Recipient of(WorkRecord record) {
        UUID tenantId = currentUser.requireMember().tenantId();
        Recipient customer = jdbcClient
                .sql("select name, email, phone from customers where tenant_id = ? and id = ?")
                .params(tenantId, record.customerId())
                .query((rs, row) -> new Recipient(
                        rs.getString(1),
                        Optional.ofNullable(rs.getString(2)),
                        Optional.ofNullable(rs.getString(3)),
                        Optional.empty(),
                        Optional.empty()))
                .single();
        if (record.leadId().isPresent()) {
            return jdbcClient
                    .sql("select person_name, email, phone, name, amount from leads where tenant_id = ? and id = ?")
                    .params(tenantId, record.leadId().get())
                    .query((rs, row) -> new Recipient(
                            rs.getString(1),
                            Optional.ofNullable(rs.getString(2)).or(() -> customer.email()),
                            Optional.ofNullable(rs.getString(3)).or(() -> customer.phone()),
                            Optional.of(rs.getString(4)),
                            Optional.ofNullable(rs.getBigDecimal(5))))
                    .single();
        }
        if (record.projectId().isPresent()) {
            return jdbcClient
                    .sql("select name, amount from projects where tenant_id = ? and id = ?")
                    .params(tenantId, record.projectId().get())
                    .query((rs, row) -> new Recipient(
                            customer.personName(),
                            customer.email(),
                            customer.phone(),
                            Optional.of(rs.getString(1)),
                            Optional.ofNullable(rs.getBigDecimal(2))))
                    .single();
        }
        return customer;
    }
}
