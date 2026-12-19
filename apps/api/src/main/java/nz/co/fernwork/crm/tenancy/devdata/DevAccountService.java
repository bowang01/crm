package nz.co.fernwork.crm.tenancy.devdata;

import java.util.List;
import java.util.Optional;
import nz.co.fernwork.crm.tenancy.devdata.dto.DevAccountsResponse;
import nz.co.fernwork.crm.tenancy.devdata.dto.DevAccountsResponse.DevAccountResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Local development only: lists the members of every business so the sign-in page can offer them with one
 * click. It answers only when CRM_DEV_SEED_PASSWORD is set (the password the seeded accounts share), which
 * production never does; without it the answer is empty and nothing is read. Plain SQL across tenants,
 * because nobody is signed in yet.
 */
@Service
public class DevAccountService {

    private final JdbcClient jdbcClient;
    private final String password;

    DevAccountService(JdbcClient jdbcClient, @Value("${crm.dev-seed.password:}") String password) {
        this.jdbcClient = jdbcClient;
        this.password = password;
    }

    @Transactional(readOnly = true)
    public DevAccountsResponse accounts() {
        if (password.isBlank()) {
            return new DevAccountsResponse(Optional.empty(), List.of());
        }
        List<DevAccountResponse> accounts = jdbcClient
                .sql("""
                        select u.email, u.display_name, t.name as business, r.name as role, team.name as team,
                               m.status
                        from tenant_memberships m
                        join users u on u.id = m.user_id
                        join tenants t on t.id = m.tenant_id
                        join roles r on r.tenant_id = m.tenant_id and r.id = m.role_id
                        left join teams team on team.tenant_id = m.tenant_id and team.id = m.team_id
                        where m.deleted_at is null and t.deleted_at is null
                        order by t.name, r.is_admin desc, r.name, u.display_name
                        """)
                .query((rs, row) -> new DevAccountResponse(
                        rs.getString("email"),
                        rs.getString("display_name"),
                        rs.getString("business"),
                        rs.getString("role"),
                        Optional.ofNullable(rs.getString("team")),
                        "ACTIVE".equals(rs.getString("status"))))
                .list();
        return new DevAccountsResponse(Optional.of(password), accounts);
    }
}
