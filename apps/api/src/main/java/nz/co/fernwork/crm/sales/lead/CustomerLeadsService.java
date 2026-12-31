package nz.co.fernwork.crm.sales.lead;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The leads of one customer, across all owners, for the customer model: deleting a customer, handing it
 * over with its open leads, and marking the person as notified. These are reviewed exceptions of
 * docs/architecture.md, because the leads can belong to colleagues. Plain SQL with the tenant and
 * soft-delete conditions; bulk updates increase the version. Callers lock the customer first.
 */
@Service
public class CustomerLeadsService {

    private final JdbcClient jdbcClient;

    CustomerLeadsService(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Whether the customer has a lead that is not won, lost or disqualified. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean hasOpenLeads(UUID tenantId, UUID customerId) {
        return jdbcClient
                .sql("""
                        select exists (
                            select 1 from leads
                            where tenant_id = ? and customer_id = ? and deleted_at is null and closed_at is null
                        )
                        """)
                .params(tenantId, customerId)
                .query(Boolean.class)
                .single();
    }

    /**
     * Moves the open leads of the customer that the old owner owns to the new owner and team. Locks them
     * first (after the customer), so the caller can lock the new owner's membership after the leads.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<UUID> lockOpenLeadsOf(UUID tenantId, UUID customerId, UUID ownerId) {
        return jdbcClient
                .sql("""
                        select id from leads
                        where tenant_id = ? and customer_id = ? and owner_id = ? and deleted_at is null
                          and closed_at is null
                        order by id
                        for update
                        """)
                .params(tenantId, customerId, ownerId)
                .query(UUID.class)
                .list();
    }

    /** Gives the leads locked by {@link #lockOpenLeadsOf} to the new owner; owner and team move together. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void handOver(UUID tenantId, List<UUID> leadIds, UUID newOwnerId, Optional<UUID> newTeamId, Instant now) {
        if (leadIds.isEmpty()) {
            return;
        }
        jdbcClient
                .sql("""
                        update leads set owner_id = ?, team_id = ?, updated_at = ?, version = version + 1
                        where tenant_id = ? and id = any(?) and deleted_at is null
                        """)
                .params(newOwnerId, newTeamId.orElse(null), Timestamp.from(now), tenantId, leadIds.toArray(UUID[]::new))
                .update();
    }

    /** The person has been told: every pending lead of the customer is marked too (IPP3A). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void markPrivacyNotified(UUID tenantId, UUID customerId, Instant now) {
        jdbcClient
                .sql("""
                        update leads
                        set privacy_notice_status = 'NOTIFIED', privacy_notified_at = ?, updated_at = ?,
                            version = version + 1
                        where tenant_id = ? and customer_id = ? and deleted_at is null
                          and privacy_notice_status = 'PENDING'
                        """)
                .params(Timestamp.from(now), Timestamp.from(now), tenantId, customerId)
                .update();
    }
}
