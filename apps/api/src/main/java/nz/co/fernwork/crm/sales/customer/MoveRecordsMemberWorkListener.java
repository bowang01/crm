package nz.co.fernwork.crm.sales.customer;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.OwnedRows;
import nz.co.fernwork.crm.tenancy.spi.MemberWorkListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves the customers, leads, projects and quotes of a member whose team changes, and gives their customers, open
 * leads and unfinished projects to the successor when they are deactivated (docs/adr/0023). Quotes, closed leads and
 * completed projects stay. Runs before the listeners whose rows follow these records.
 */
@Component
@Order(MemberWorkListener.RECORDS_FIRST)
class MoveRecordsMemberWorkListener implements MemberWorkListener {

    private static final List<String> OWNED_TABLES = List.of("customers", "leads", "projects", "quotes");

    /** Which rows of a table are open work. */
    private record Open(OpenWork kind, String table, String condition) {}

    private static final List<Open> OPEN = List.of(
            new Open(OpenWork.CUSTOMERS, "customers", "true"),
            new Open(OpenWork.LEADS, "leads", "closed_at is null"),
            new Open(OpenWork.PROJECTS, "projects", "completed_at is null"));

    private final OwnedRows ownedRows;

    MoveRecordsMemberWorkListener(OwnedRows ownedRows) {
        this.ownedRows = ownedRows;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void teamChanged(UUID tenantId, UUID userId, Optional<UUID> newTeamId) {
        OWNED_TABLES.forEach(table -> ownedRows.changeTeam(table, tenantId, userId, newTeamId));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivated(UUID tenantId, UUID userId, UUID successorId, Optional<UUID> successorTeamId) {
        OPEN.forEach(open ->
                ownedRows.giveTo(open.table(), open.condition(), "", tenantId, userId, successorId, successorTeamId));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<OpenWork, Long> openWork(UUID tenantId, UUID userId) {
        Map<OpenWork, Long> counts = new EnumMap<>(OpenWork.class);
        OPEN.forEach(
                open -> counts.put(open.kind(), ownedRows.count(open.table(), open.condition(), tenantId, userId)));
        return counts;
    }
}
