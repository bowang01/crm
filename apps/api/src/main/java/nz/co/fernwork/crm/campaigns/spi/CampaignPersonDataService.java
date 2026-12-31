package nz.co.fernwork.crm.campaigns.spi;

import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** Admin-only privacy data, including history from soft-deleted records. */
@Service
public class CampaignPersonDataService {
    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final CurrentUser currentUser;

    CampaignPersonDataService(JdbcClient jdbcClient, JsonMapper jsonMapper, CurrentUser currentUser) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.currentUser = currentUser;
    }

    @Transactional(readOnly = true)
    public List<ObjectNode> export(UUID customerId) {
        return jdbcClient.sql("""
                select (to_jsonb(r) - 'tenant_id' - 'version' - 'unsubscribe_token'
                    || jsonb_build_object('campaign_name', c.name))::text
                from campaign_recipients r join campaigns c on c.tenant_id = r.tenant_id and c.id = r.campaign_id
                where r.tenant_id = ? and r.customer_id = ? order by r.send_at, r.id
                """).params(adminTenant(), customerId).query(String.class).list().stream()
                .map(json -> (ObjectNode) jsonMapper.readTree(json))
                .toList();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(UUID customerId) {
        jdbcClient
                .sql("delete from campaign_recipients where tenant_id = ? and customer_id = ?")
                .params(adminTenant(), customerId)
                .update();
    }

    private UUID adminTenant() {
        var member = currentUser.requireMember();
        if (!member.admin()) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member.tenantId();
    }
}
