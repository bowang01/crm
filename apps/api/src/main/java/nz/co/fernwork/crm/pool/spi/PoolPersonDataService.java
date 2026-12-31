package nz.co.fernwork.crm.pool.spi;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
 * What the privacy requests (compliance module) need from the pool: the enquiries of one person, to export,
 * correct and purge them (docs/domain-model.md, "Pool"). An enquiry belongs to the person when it has one of
 * the emails (case ignored) or phones (digits only) held about them, or was taken into one of their leads.
 * Admins only, and a reviewed exception to the query filters (docs/architecture.md): plain SQL that ignores the
 * soft-delete condition, with the tenant condition always there. The purge runs before the sales purge,
 * because a taken enquiry points at its lead.
 */
@Service
public class PoolPersonDataService {

    private static final List<String> HIDDEN_COLUMNS = List.of("tenant_id", "version");

    /** The rows of the person: by email, by phone digits, or by the lead that took them. */
    private static final String OF_THE_PERSON = """
            tenant_id = ? and (lower(email) = any (?)
                or regexp_replace(coalesce(phone, ''), '[^0-9]', '', 'g') = any (?)
                or lead_id in (select id from leads where tenant_id = ? and customer_id = ?))
            """;

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;
    private final Clock clock;

    PoolPersonDataService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** The corrected details; a blank value clears the field, except the name. */
    public record PoolCorrection(
            String name, Optional<String> companyName, Optional<String> phone, Optional<String> email) {}

    /** The enquiries of the person, under "poolEnquiries". */
    @Transactional(readOnly = true)
    public Map<String, List<ObjectNode>> export(UUID customerId, Set<String> emails, Set<String> phones) {
        UUID tenantId = requireAdmin().tenantId();
        List<ObjectNode> rows = new ArrayList<>();
        for (String json : jdbcClient
                .sql("select to_jsonb(t)::text from pool_enquiries t where " + OF_THE_PERSON + " order by id")
                .params(tenantId, array(emails), array(phones), tenantId, customerId)
                .query(String.class)
                .list()) {
            ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
            row.remove(HIDDEN_COLUMNS);
            rows.add(row);
        }
        return Map.of("poolEnquiries", rows);
    }

    /**
     * Replaces name, company, phone and email on the enquiries of the person. The row keeps an email or a
     * phone (the table needs one), so a correction that clears both leaves them as they are.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void correct(UUID customerId, Set<String> emails, Set<String> phones, PoolCorrection correction) {
        UUID tenantId = requireAdmin().tenantId();
        String phone = clean(correction.phone());
        String email = clean(correction.email());
        boolean hasContact = phone != null || email != null;
        jdbcClient
                .sql("update pool_enquiries set name = ?, company_name = ?,"
                        + (hasContact ? " phone = ?, email = ?," : "")
                        + " updated_at = ?, version = version + 1 where " + OF_THE_PERSON)
                .params(params(
                        hasContact,
                        correction.name().strip(),
                        clean(correction.companyName()),
                        phone,
                        email,
                        Timestamp.from(clock.instant()),
                        tenantId,
                        array(emails),
                        array(phones),
                        tenantId,
                        customerId))
                .update();
    }

    /** Physically deletes the enquiries of the person. Before the sales purge: a taken one points at its lead. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId, Set<String> emails, Set<String> phones) {
        UUID tenantId = requireAdmin().tenantId();
        jdbcClient
                .sql("delete from pool_enquiries where " + OF_THE_PERSON)
                .params(tenantId, array(emails), array(phones), tenantId, customerId)
                .update();
    }

    private static Object[] params(boolean withContact, Object... all) {
        // all = name, company, phone, email, updatedAt, then the person filter
        List<Object> list = new ArrayList<>();
        list.add(all[0]);
        list.add(all[1]);
        if (withContact) {
            list.add(all[2]);
            list.add(all[3]);
        }
        for (int i = 4; i < all.length; i++) {
            list.add(all[i]);
        }
        return list.toArray();
    }

    private static String[] array(Set<String> values) {
        return values.toArray(new String[0]);
    }

    private static String clean(Optional<String> value) {
        return value.map(String::strip).filter(text -> !text.isEmpty()).orElse(null);
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }
}
