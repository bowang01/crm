package nz.co.fernwork.crm.messaging.conversation;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.OwnedRows;
import nz.co.fernwork.crm.tenancy.spi.MemberWorkListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Conversations and unsent email files follow their owner's team; on deactivating, the conversations follow their lead, project or customer to the successor (docs/adr/0023). */
@Component
@Order(MemberWorkListener.FOLLOWING_RECORDS)
class MoveConversationsMemberWorkListener implements MemberWorkListener {

    private final OwnedRows ownedRows;

    MoveConversationsMemberWorkListener(OwnedRows ownedRows) {
        this.ownedRows = ownedRows;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void teamChanged(UUID tenantId, UUID userId, Optional<UUID> newTeamId) {
        ownedRows.changeTeam("conversations", tenantId, userId, newTeamId);
        ownedRows.changeTeam("message_attachments", tenantId, userId, newTeamId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivated(UUID tenantId, UUID userId, UUID successorId, Optional<UUID> successorTeamId) {
        ownedRows.giveFollowingRecord("conversations", tenantId, userId, successorId, successorTeamId);
    }
}
