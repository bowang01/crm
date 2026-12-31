package nz.co.fernwork.crm.settings.lifecyclestage;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Which stages are in use. Plain SQL, so it names the tenant itself and sees records of every owner:
 * the reviewed exception "checking whether a lifecycle stage is in use" of docs/architecture.md.
 * Only rows that are not deleted count; deleted rows keep a valid link, because a stage is only ever
 * soft-deleted. Writes that link a lead, project or customer to a stage must lock that stage row for
 * share first ("Settings rows in use" in docs/architecture.md), so a count here cannot miss them.
 */
@Component
class LifecycleStageUsage {

    private final JdbcClient jdbcClient;

    LifecycleStageUsage(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Leads, projects or customers per stage, for the given stages only. */
    Map<UUID, Long> countRecords(UUID tenantId, StageKind kind, Collection<UUID> stageIds) {
        Map<UUID, Long> counts = new HashMap<>();
        if (stageIds.isEmpty()) {
            return counts;
        }
        String table = switch (kind) {
            case LEAD -> "leads";
            case PROJECT -> "projects";
            case CUSTOMER -> "customers";
        };
        jdbcClient
                .sql("select stage_id, count(*) from " + table
                        + " where tenant_id = ? and deleted_at is null and stage_id = any(?) group by stage_id")
                .params(tenantId, stageIds.toArray(UUID[]::new))
                .query((rs, row) -> counts.put(rs.getObject(1, UUID.class), rs.getLong(2)))
                .list();
        return counts;
    }

    /** The customer statuses tenant_settings points to. */
    Set<UUID> settingsReferences(UUID tenantId) {
        Set<UUID> ids = new HashSet<>();
        jdbcClient
                .sql("select new_customer_stage_id, won_customer_stage_id from tenant_settings"
                        + " where tenant_id = ? and deleted_at is null")
                .param(tenantId)
                .query((rs, row) -> {
                    ids.add(rs.getObject(1, UUID.class));
                    ids.add(rs.getObject(2, UUID.class));
                    return row;
                })
                .list();
        return ids;
    }
}
