package nz.co.fernwork.crm.shared.persistence;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Native updates of the rows a member owns (owner_id, team_id), for the modules that move them when the member
 * changes team or is deactivated (tenancy.spi.MemberWorkListener, docs/adr/0023). They carry the tenant condition,
 * skip deleted rows and ignore the access scope: a reviewed exception (docs/architecture.md). Table names and
 * conditions are constants of the calling class, never input.
 */
@Component
public class OwnedRows {

    private static final String OWNED_BY = " and tenant_id = :tenantId and owner_id = :userId and deleted_at is null";

    private final EntityManager entityManager;
    private final Clock clock;

    OwnedRows(EntityManager entityManager, Clock clock) {
        this.entityManager = entityManager;
        this.clock = clock;
    }

    /** Sets team_id on every row of the table the member owns. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int changeTeam(String table, UUID tenantId, UUID userId, Optional<UUID> teamId) {
        return entityManager
                .createNativeQuery("update " + table
                        + " set team_id = :teamId, updated_at = :now, version = version + 1 where true" + OWNED_BY)
                .setParameter("teamId", NativeParameters.uuid(teamId))
                .setParameter("now", clock.instant())
                .setParameter("tenantId", tenantId)
                .setParameter("userId", userId)
                .executeUpdate();
    }

    /**
     * Gives the rows of the member that match the condition to the successor, with the successor's team.
     *
     * @param alsoSet more assignments, e.g. ", calendar_sync_state = 'PENDING'"; empty for none
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int giveTo(
            String table,
            String condition,
            String alsoSet,
            UUID tenantId,
            UUID userId,
            UUID successorId,
            Optional<UUID> successorTeamId) {
        return entityManager
                .createNativeQuery("update " + table
                        + " set owner_id = :successorId, team_id = :teamId, updated_at = :now, version = version + 1"
                        + alsoSet + " where " + condition + OWNED_BY)
                .setParameter("successorId", successorId)
                .setParameter("teamId", NativeParameters.uuid(successorTeamId))
                .setParameter("now", clock.instant())
                .setParameter("tenantId", tenantId)
                .setParameter("userId", userId)
                .executeUpdate();
    }

    /**
     * Gives the rows of the member that follow a record (a project, else a lead, else a customer) to the successor
     * when that record now belongs to the successor, e.g. after it moved the same way. A won lead's rows keep
     * lead_id and get project_id, and follow the project, as on a hand-over (MoveConversationsHandOverListener).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int giveFollowingRecord(
            String table, UUID tenantId, UUID userId, UUID successorId, Optional<UUID> successorTeamId) {
        return giveTo(
                table,
                "((project_id is not null and project_id in " + ownedBySuccessor("projects") + ")"
                        + " or (project_id is null and lead_id is not null and lead_id in "
                        + ownedBySuccessor("leads") + ")"
                        + " or (project_id is null and lead_id is null and customer_id in "
                        + ownedBySuccessor("customers") + "))",
                "",
                tenantId,
                userId,
                successorId,
                successorTeamId);
    }

    /** Gives the rows of the member on projects that now belong to the successor (column project_id). */
    @Transactional(propagation = Propagation.MANDATORY)
    public int giveFollowingProject(
            String table, UUID tenantId, UUID userId, UUID successorId, Optional<UUID> successorTeamId) {
        return giveTo(
                table,
                "project_id in " + ownedBySuccessor("projects"),
                "",
                tenantId,
                userId,
                successorId,
                successorTeamId);
    }

    /** The ids of the successor's live rows of a record table, as a subselect; table is a constant. */
    private static String ownedBySuccessor(String table) {
        return "(select id from " + table
                + " where tenant_id = :tenantId and owner_id = :successorId and deleted_at is null)";
    }

    /** How many rows of the member match the condition. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long count(String table, String condition, UUID tenantId, UUID userId) {
        Number count = (Number) entityManager
                .createNativeQuery("select count(*) from " + table + " where " + condition + OWNED_BY)
                .setParameter("tenantId", tenantId)
                .setParameter("userId", userId)
                .getSingleResult();
        return count.longValue();
    }
}
