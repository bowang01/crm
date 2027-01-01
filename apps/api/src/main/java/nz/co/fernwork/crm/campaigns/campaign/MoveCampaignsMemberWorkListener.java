package nz.co.fernwork.crm.campaigns.campaign;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.OwnedRows;
import nz.co.fernwork.crm.tenancy.spi.MemberWorkListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Campaigns follow their owner's team. They stay with the owner on deactivating (docs/adr/0023). */
@Component
@Order(MemberWorkListener.FOLLOWING_RECORDS)
class MoveCampaignsMemberWorkListener implements MemberWorkListener {

    private final OwnedRows ownedRows;

    MoveCampaignsMemberWorkListener(OwnedRows ownedRows) {
        this.ownedRows = ownedRows;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void teamChanged(UUID tenantId, UUID userId, Optional<UUID> newTeamId) {
        ownedRows.changeTeam("campaigns", tenantId, userId, newTeamId);
    }
}
