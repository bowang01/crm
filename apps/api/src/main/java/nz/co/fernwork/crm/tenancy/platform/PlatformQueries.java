package nz.co.fernwork.crm.tenancy.platform;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.platform.dto.PlatformTenantResponse;
import nz.co.fernwork.crm.tenancy.tenant.TenantStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the platform area reads about the businesses (docs/adr/0017). Reviewed exception (docs/architecture.md):
 * plain SQL across all tenants, because the platform admin works with no tenant. It reads the tenants, the number
 * of their active members and who their admins are; never customers, leads, projects, invoices or settings.
 */
@Component
class PlatformQueries {

    private final JdbcClient jdbcClient;

    PlatformQueries(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** The businesses, newest first; q matches part of the name, case ignored. */
    @Transactional(readOnly = true)
    PageResponse<PlatformTenantResponse> list(Optional<String> q, PageParams page) {
        Optional<String> pattern = q.map(String::strip)
                .filter(text -> !text.isEmpty())
                .map(text -> "%" + escapeLike(text.toLowerCase()) + "%");
        String where = "where t.deleted_at is null"
                + pattern.map(value -> " and lower(t.name) like :pattern escape '\\'")
                        .orElse("");
        Map<String, Object> parameters = new HashMap<>();
        pattern.ifPresent(value -> parameters.put("pattern", value));

        long total = jdbcClient
                .sql("select count(*) from tenants t " + where)
                .params(parameters)
                .query(Long.class)
                .single();
        parameters.put("limit", page.pageSize());
        parameters.put("offset", page.offset());
        List<TenantRow> rows = jdbcClient
                .sql("""
                        select t.id, t.name, t.status, t.plan, t.time_zone, t.created_at,
                               (select count(*) from tenant_memberships m
                                join users u on u.id = m.user_id and u.is_active and u.deleted_at is null
                                where m.tenant_id = t.id and m.status = 'ACTIVE' and m.deleted_at is null)
                               as active_members
                        from tenants t
                        """ + where + """

                        order by t.created_at desc, t.id
                        limit :limit offset :offset
                        """)
                .params(parameters)
                .query(PlatformQueries::tenantRow)
                .list();
        Map<UUID, List<PlatformTenantResponse.Admin>> admins =
                admins(rows.stream().map(TenantRow::id).toList());
        List<PlatformTenantResponse> items = rows.stream()
                .map(row -> row.toResponse(admins.getOrDefault(row.id(), List.of())))
                .toList();
        return new PageResponse<>(items, page.page(), page.pageSize(), total);
    }

    /** Whether the user is an active admin of the business: who a set-up link may be made for. */
    @Transactional(readOnly = true)
    boolean isAdminOf(UUID tenantId, UUID userId) {
        return jdbcClient
                .sql("""
                        select exists(
                            select 1 from tenant_memberships m
                            join roles r on r.tenant_id = m.tenant_id and r.id = m.role_id
                                 and r.is_admin and r.deleted_at is null
                            join tenants t on t.id = m.tenant_id and t.deleted_at is null
                            where m.tenant_id = :tenantId and m.user_id = :userId
                              and m.status = 'ACTIVE' and m.deleted_at is null)
                        """)
                .param("tenantId", tenantId)
                .param("userId", userId)
                .query(Boolean.class)
                .single();
    }

    private Map<UUID, List<PlatformTenantResponse.Admin>> admins(List<UUID> tenantIds) {
        Map<UUID, List<PlatformTenantResponse.Admin>> byTenant = new HashMap<>();
        if (tenantIds.isEmpty()) {
            return byTenant;
        }
        jdbcClient
                .sql("""
                        select m.tenant_id, u.id, u.display_name, u.email, u.password_hash is not null as password_set
                        from tenant_memberships m
                        join roles r on r.tenant_id = m.tenant_id and r.id = m.role_id
                             and r.is_admin and r.deleted_at is null
                        join users u on u.id = m.user_id and u.is_active and u.deleted_at is null
                        where m.tenant_id in (:tenantIds) and m.status = 'ACTIVE' and m.deleted_at is null
                        order by u.display_name, u.id
                        """)
                .param("tenantIds", tenantIds)
                .query((rs, row) -> {
                    byTenant.computeIfAbsent(rs.getObject("tenant_id", UUID.class), id -> new ArrayList<>())
                            .add(new PlatformTenantResponse.Admin(
                                    rs.getObject("id", UUID.class),
                                    rs.getString("display_name"),
                                    rs.getString("email"),
                                    rs.getBoolean("password_set")));
                    return row;
                })
                .list();
        return byTenant;
    }

    private record TenantRow(
            UUID id,
            String name,
            TenantStatus status,
            String plan,
            String timeZone,
            Instant createdAt,
            int activeMembers) {

        PlatformTenantResponse toResponse(List<PlatformTenantResponse.Admin> admins) {
            return new PlatformTenantResponse(id, name, status, plan, timeZone, createdAt, activeMembers, admins);
        }
    }

    private static TenantRow tenantRow(ResultSet rs, int row) throws SQLException {
        return new TenantRow(
                rs.getObject("id", UUID.class),
                rs.getString("name"),
                TenantStatus.valueOf(rs.getString("status")),
                rs.getString("plan"),
                rs.getString("time_zone"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getInt("active_members"));
    }

    /** Makes % and _ in a search term match themselves. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
