package nz.co.fernwork.crm.campaigns.campaign;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface CampaignRecipientRepository extends Repository<CampaignRecipient, UUID> {
    CampaignRecipient save(CampaignRecipient recipient);

    interface DeliveryTarget {
        UUID getCampaignId();

        UUID getCustomerId();
    }

    @Query("select r.campaignId as campaignId, r.customerId as customerId from CampaignRecipient r where r.id = :id")
    Optional<DeliveryTarget> deliveryTarget(UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from CampaignRecipient r where r.id = :id")
    Optional<CampaignRecipient> lock(UUID id);

    @Query("""
            select count(r) > 0 from CampaignRecipient r
            where r.campaignId = :campaignId and r.status in ('QUEUED', 'SENDING')
            """)
    boolean hasPending(UUID campaignId);
}
