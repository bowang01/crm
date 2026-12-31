package nz.co.fernwork.crm.compliance.privacyrequest;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.compliance.privacyrequest.dto.PrivacyRequestResponse;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Reads the privacy requests of one tenant with the name of the person. Plain SQL with the tenant condition;
 * the name is read also for a deleted customer, because a request about it is still open.
 */
@Component
class PrivacyRequestQueries {

    private static final String SELECT = """
            select request.id, request.type, request.status, request.customer_id, customer.name as person_name,
                   request.received_at, request.due_at, request.completed_at, request.outcome_note, request.version
            from privacy_requests request
            left join customers customer on customer.tenant_id = request.tenant_id and customer.id = request.customer_id
            where request.tenant_id = ? and request.deleted_at is null
            """;

    private final JdbcClient jdbcClient;

    PrivacyRequestQueries(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    PageResponse<PrivacyRequestResponse> list(UUID tenantId, PageParams page) {
        List<PrivacyRequestResponse> items = jdbcClient
                .sql(SELECT + " order by request.received_at desc, request.id limit ? offset ?")
                .params(tenantId, page.pageSize(), page.offset())
                .query(PrivacyRequestQueries::map)
                .list();
        long total = jdbcClient
                .sql("select count(*) from privacy_requests where tenant_id = ? and deleted_at is null")
                .params(tenantId)
                .query(Long.class)
                .single();
        return new PageResponse<>(items, page.page(), page.pageSize(), total);
    }

    Optional<PrivacyRequestResponse> find(UUID tenantId, UUID id) {
        return jdbcClient
                .sql(SELECT + " and request.id = ?")
                .params(tenantId, id)
                .query(PrivacyRequestQueries::map)
                .optional();
    }

    private static PrivacyRequestResponse map(ResultSet rs, int row) throws SQLException {
        return new PrivacyRequestResponse(
                rs.getObject("id", UUID.class),
                PrivacyRequestType.valueOf(rs.getString("type")),
                PrivacyRequestStatus.valueOf(rs.getString("status")),
                Optional.ofNullable(rs.getObject("customer_id", UUID.class)),
                Optional.ofNullable(rs.getString("person_name")),
                rs.getObject("received_at", OffsetDateTime.class).toInstant(),
                rs.getObject("due_at", OffsetDateTime.class).toInstant(),
                Optional.ofNullable(rs.getObject("completed_at", OffsetDateTime.class))
                        .map(OffsetDateTime::toInstant),
                Optional.ofNullable(rs.getString("outcome_note")),
                rs.getInt("version"));
    }
}
