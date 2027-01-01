package nz.co.fernwork.crm.tenancy.spi;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Called in the transaction that changes a member's team or deactivates them, after their membership was locked for
 * update (docs/adr/0023-teams-deactivation-and-password-reset.md). Each module moves the rows of its own tables with
 * native updates that carry the tenant condition and ignore the access scope (a reviewed exception,
 * docs/architecture.md).
 *
 * <p>Listeners run in the order of {@link org.springframework.core.annotation.Order}: sales first (customers, leads and
 * projects), so rows that follow their record (conversations, invoices, reviews) can see where it went.
 */
public interface MemberWorkListener {

    /** The order of the sales listener; listeners whose rows follow a record come after it. */
    int RECORDS_FIRST = 0;

    /** The order of the listeners that move rows following a record. */
    int FOLLOWING_RECORDS = 10;

    /**
     * The member moved to another team (or none): team_id on every row they own changes with them, deleted rows
     * left as they are.
     */
    default void teamChanged(UUID tenantId, UUID userId, Optional<UUID> newTeamId) {}

    /**
     * The member is deactivated: their open work moves to the successor, with the successor's team. Done work stays
     * with them.
     */
    default void deactivated(UUID tenantId, UUID userId, UUID successorId, Optional<UUID> successorTeamId) {}

    /** How much open work of the member would move, per kind; shown before deactivating. */
    default Map<OpenWork, Long> openWork(UUID tenantId, UUID userId) {
        return Map.of();
    }

    /** The kinds of open work that move when a member is deactivated. */
    enum OpenWork {
        CUSTOMERS,
        LEADS,
        PROJECTS,
        TASKS,
        MEETINGS
    }
}
