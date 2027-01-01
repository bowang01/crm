package nz.co.fernwork.crm.activities.task;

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
 * Activities, tasks, meetings and files follow their owner's team. On deactivating, the open tasks and planned
 * meetings (no result saved yet) go to the successor, whatever record they belong to; a moved meeting is synced to
 * the successor's calendar, as on a hand-over. Done work stays (docs/adr/0023).
 */
@Component
@Order(MemberWorkListener.FOLLOWING_RECORDS)
class MoveWorkMemberWorkListener implements MemberWorkListener {

    private static final List<String> OWNED_TABLES = List.of("activities", "tasks", "meetings", "attachments");
    private static final String OPEN_TASKS = "status = 'OPEN'";
    private static final String PLANNED_MEETINGS = "done_at is null";
    private static final String SYNC_MEETING = ", calendar_sync_state = 'PENDING', calendar_attempts = 0";

    private final OwnedRows ownedRows;

    MoveWorkMemberWorkListener(OwnedRows ownedRows) {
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
        ownedRows.giveTo("tasks", OPEN_TASKS, "", tenantId, userId, successorId, successorTeamId);
        ownedRows.giveTo("meetings", PLANNED_MEETINGS, SYNC_MEETING, tenantId, userId, successorId, successorTeamId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<OpenWork, Long> openWork(UUID tenantId, UUID userId) {
        return Map.of(
                OpenWork.TASKS, ownedRows.count("tasks", OPEN_TASKS, tenantId, userId),
                OpenWork.MEETINGS, ownedRows.count("meetings", PLANNED_MEETINGS, tenantId, userId));
    }
}
