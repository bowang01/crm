package nz.co.fernwork.crm.delivery.review;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.OwnedRows;
import nz.co.fernwork.crm.tenancy.spi.MemberWorkListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** On deactivating, the member's reviews follow their project to the successor, as on a hand-over. A team change leaves them: their team_id is the owner's team at that time (docs/adr/0023). */
@Component
@Order(MemberWorkListener.FOLLOWING_RECORDS)
class MoveReviewsMemberWorkListener implements MemberWorkListener {

    private final OwnedRows ownedRows;

    MoveReviewsMemberWorkListener(OwnedRows ownedRows) {
        this.ownedRows = ownedRows;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivated(UUID tenantId, UUID userId, UUID successorId, Optional<UUID> successorTeamId) {
        ownedRows.giveFollowingProject("reviews", tenantId, userId, successorId, successorTeamId);
    }
}
