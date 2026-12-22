package nz.co.fernwork.crm.sales.spi;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
 * What the privacy requests (compliance module) need from the sales tables: find the person, export their
 * rows, correct their details and physically delete everything about them (docs/domain-model.md,
 * "Privacy requests"). A person is one customer with its leads, projects and quotes.
 *
 * <p>Admins only, and a reviewed exception to the query filters (docs/architecture.md): plain SQL that
 * ignores the soft-delete condition and the access scope, because a deleted record is still personal
 * information and must be exported or purged. The tenant condition is always there. The customer row is
 * locked first, as everywhere else.
 */
@Service
public class CustomerPersonDataService {

    private static final List<String> HIDDEN_COLUMNS = List.of("tenant_id", "version", "answer_token");

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;
    private final Clock clock;

    CustomerPersonDataService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** A customer found by a search, deleted ones included. */
    public record PersonMatch(
            UUID id,
            String name,
            Optional<String> companyName,
            Optional<String> email,
            Optional<String> phone,
            boolean deleted) {}

    /**
     * The person behind a customer: their name, every email address held about them (lower case) and every
     * phone number (digits only, at least 6, the rule of matching customers).
     */
    public record PersonInfo(UUID customerId, String name, boolean deleted, Set<String> emails, Set<String> phones) {}

    /** The corrected details; a blank value clears the field, except the name. */
    public record PersonCorrection(
            String name,
            Optional<String> companyName,
            Optional<String> jobTitle,
            Optional<String> phone,
            Optional<String> email,
            Optional<String> addressLine1,
            Optional<String> addressLine2,
            Optional<String> suburb,
            Optional<String> city,
            Optional<String> postcode,
            Optional<String> remark) {}

    /** Customers whose name, email or phone contains the text, deleted ones too. At most 20. */
    @Transactional(readOnly = true)
    public List<PersonMatch> search(String text) {
        UUID tenantId = requireAdmin().tenantId();
        String like = "%"
                + text.strip()
                        .toLowerCase()
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_") + "%";
        return jdbcClient
                .sql("""
                        select id, name, company_name, email, phone, deleted_at is not null as deleted
                        from customers
                        where tenant_id = ?
                          and (lower(name) like ? or lower(coalesce(email, '')) like ? or coalesce(phone, '') like ?)
                        order by name, id
                        limit 20
                        """)
                .params(tenantId, like, like, like)
                .query((rs, row) -> new PersonMatch(
                        rs.getObject("id", UUID.class),
                        rs.getString("name"),
                        Optional.ofNullable(rs.getString("company_name")),
                        Optional.ofNullable(rs.getString("email")),
                        Optional.ofNullable(rs.getString("phone")),
                        rs.getBoolean("deleted")))
                .list();
    }

    /**
     * Locks the customer row, deleted or not, before anything about the person is read or changed, so nobody
     * adds a lead, activity or file meanwhile. Call it first; false when the customer does not exist.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lock(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        return !jdbcClient
                .sql("select id from customers where tenant_id = ? and id = ? for update")
                .params(tenantId, customerId)
                .query(UUID.class)
                .list()
                .isEmpty();
    }

    @Transactional(readOnly = true)
    public Optional<PersonInfo> find(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        return jdbcClient
                .sql("select name, deleted_at is not null as deleted from customers where tenant_id = ? and id = ?")
                .params(tenantId, customerId)
                .query((rs, row) -> new PersonInfo(
                        customerId,
                        rs.getString("name"),
                        rs.getBoolean("deleted"),
                        emails(tenantId, customerId),
                        phones(tenantId, customerId)))
                .optional();
    }

    /** Every table of the sales module with the rows about the person, as JSON objects without tenant and version. */
    @Transactional(readOnly = true)
    public Map<String, List<ObjectNode>> export(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        Map<String, List<ObjectNode>> sections = new LinkedHashMap<>();
        sections.put(
                "customers",
                rows(
                        "select to_jsonb(t)::text from customers t where tenant_id = ? and id = ? order by id",
                        tenantId,
                        customerId));
        sections.put(
                "leads",
                rows(
                        "select to_jsonb(t)::text from leads t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        sections.put("leadStageHistory", rows("""
                select to_jsonb(t)::text from lead_stage_history t
                where tenant_id = ? and lead_id in (select id from leads where tenant_id = t.tenant_id and customer_id = ?)
                order by id
                """, tenantId, customerId));
        sections.put(
                "projects",
                rows(
                        "select to_jsonb(t)::text from projects t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        sections.put(
                "quotes",
                rows(
                        "select to_jsonb(t)::text from quotes t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        sections.put("quoteLines", rows("""
                select to_jsonb(t)::text from quote_lines t
                where tenant_id = ? and quote_id in (select id from quotes where tenant_id = t.tenant_id and customer_id = ?)
                order by id
                """, tenantId, customerId));
        sections.put(
                "marketingConsentChanges",
                rows(
                        "select to_jsonb(t)::text from marketing_consent_changes t where tenant_id = ? and customer_id = ? order by id",
                        tenantId,
                        customerId));
        return sections;
    }

    /**
     * Replaces the details of the customer and the copy of them on each of its leads, closed and deleted ones
     * too. Returns the names of the fields that changed. Another customer with the same email: DUPLICATE_EMAIL.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<String> correct(UUID customerId, PersonCorrection correction) {
        UUID tenantId = requireAdmin().tenantId();
        Map<String, Object> old =
                jdbcClient.sql("""
                        select name, company_name, job_title, phone, email, address_line1, address_line2,
                               suburb, city, postcode, remark, deleted_at is not null as deleted
                        from customers where tenant_id = ? and id = ? for update
                        """).params(tenantId, customerId).query().singleRow();
        String email = clean(correction.email()).orElse(null);
        if (email != null && !((Boolean) old.get("deleted"))) {
            boolean taken = jdbcClient
                    .sql("""
                            select exists (select 1 from customers where tenant_id = ? and id <> ?
                                and lower(email) = lower(?) and deleted_at is null)
                            """)
                    .params(tenantId, customerId, email)
                    .query(Boolean.class)
                    .single();
            if (taken) {
                throw new CrmException(ErrorCode.DUPLICATE_EMAIL);
            }
        }
        Map<String, String> next = new LinkedHashMap<>();
        next.put("name", correction.name().strip());
        next.put("company_name", clean(correction.companyName()).orElse(null));
        next.put("job_title", clean(correction.jobTitle()).orElse(null));
        next.put("phone", clean(correction.phone()).orElse(null));
        next.put("email", email);
        next.put("address_line1", clean(correction.addressLine1()).orElse(null));
        next.put("address_line2", clean(correction.addressLine2()).orElse(null));
        next.put("suburb", clean(correction.suburb()).orElse(null));
        next.put("city", clean(correction.city()).orElse(null));
        next.put("postcode", clean(correction.postcode()).orElse(null));
        next.put("remark", clean(correction.remark()).orElse(null));
        List<String> changed = new ArrayList<>();
        next.forEach((column, value) -> {
            if (!java.util.Objects.equals(old.get(column), value)) {
                changed.add(column);
            }
        });
        Timestamp now = Timestamp.from(clock.instant());
        jdbcClient
                .sql("""
                        update customers set name = ?, company_name = ?, job_title = ?, phone = ?, email = ?,
                            address_line1 = ?, address_line2 = ?, suburb = ?, city = ?, postcode = ?, remark = ?,
                            updated_at = ?, version = version + 1
                        where tenant_id = ? and id = ?
                        """)
                .params(
                        next.get("name"),
                        next.get("company_name"),
                        next.get("job_title"),
                        next.get("phone"),
                        next.get("email"),
                        next.get("address_line1"),
                        next.get("address_line2"),
                        next.get("suburb"),
                        next.get("city"),
                        next.get("postcode"),
                        next.get("remark"),
                        now,
                        tenantId,
                        customerId)
                .update();
        // The person on each lead is a copy of the customer's details
        jdbcClient
                .sql("""
                        update leads set person_name = ?, company_name = ?, job_title = ?, phone = ?, email = ?,
                            updated_at = ?, version = version + 1
                        where tenant_id = ? and customer_id = ?
                        """)
                .params(
                        next.get("name"),
                        next.get("company_name"),
                        next.get("job_title"),
                        next.get("phone"),
                        next.get("email"),
                        now,
                        tenantId,
                        customerId)
                .update();
        return changed;
    }

    /**
     * Physically deletes the customer, its leads with their stage history, its projects and its quotes with
     * their lines. The activities module has removed its rows before this runs (foreign keys).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId) {
        UUID tenantId = requireAdmin().tenantId();
        jdbcClient
                .sql("select id from customers where tenant_id = ? and id = ? for update")
                .params(tenantId, customerId)
                .query(UUID.class)
                .single();
        delete(
                "delete from quote_lines where tenant_id = ? and quote_id in (select id from quotes where tenant_id = ? and customer_id = ?)",
                tenantId,
                customerId,
                true);
        delete("delete from quotes where tenant_id = ? and customer_id = ?", tenantId, customerId, false);
        delete("delete from projects where tenant_id = ? and customer_id = ?", tenantId, customerId, false);
        delete(
                "delete from lead_stage_history where tenant_id = ? and lead_id in (select id from leads where tenant_id = ? and customer_id = ?)",
                tenantId,
                customerId,
                true);
        delete("delete from leads where tenant_id = ? and customer_id = ?", tenantId, customerId, false);
        delete(
                "delete from marketing_consent_changes where tenant_id = ? and customer_id = ?",
                tenantId,
                customerId,
                false);
        delete("delete from customers where tenant_id = ? and id = ?", tenantId, customerId, false);
    }

    private void delete(String sql, UUID tenantId, UUID customerId, boolean twice) {
        if (twice) {
            jdbcClient.sql(sql).params(tenantId, tenantId, customerId).update();
        } else {
            jdbcClient.sql(sql).params(tenantId, customerId).update();
        }
    }

    private Set<String> emails(UUID tenantId, UUID customerId) {
        return new LinkedHashSet<>(jdbcClient
                .sql("""
                        select lower(email) from customers where tenant_id = ? and id = ? and email is not null
                        union
                        select lower(email) from leads where tenant_id = ? and customer_id = ? and email is not null
                        """)
                .params(tenantId, customerId, tenantId, customerId)
                .query(String.class)
                .list());
    }

    private Set<String> phones(UUID tenantId, UUID customerId) {
        return new LinkedHashSet<>(jdbcClient
                .sql("""
                        select digits from (
                            select regexp_replace(phone, '[^0-9]', '', 'g') as digits from customers
                            where tenant_id = ? and id = ? and phone is not null
                            union
                            select regexp_replace(phone, '[^0-9]', '', 'g') from leads
                            where tenant_id = ? and customer_id = ? and phone is not null
                        ) numbers where length(digits) >= 6
                        """)
                .params(tenantId, customerId, tenantId, customerId)
                .query(String.class)
                .list());
    }

    private List<ObjectNode> rows(String sql, Object... params) {
        List<ObjectNode> rows = new ArrayList<>();
        for (String json :
                jdbcClient.sql(sql).params(params).query(String.class).list()) {
            ObjectNode row = (ObjectNode) jsonMapper.readTree(json);
            row.remove(HIDDEN_COLUMNS);
            rows.add(row);
        }
        return rows;
    }

    private CurrentMember requireAdmin() {
        CurrentMember member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    private static Optional<String> clean(Optional<String> value) {
        return value.map(String::strip).filter(text -> !text.isEmpty());
    }
}
