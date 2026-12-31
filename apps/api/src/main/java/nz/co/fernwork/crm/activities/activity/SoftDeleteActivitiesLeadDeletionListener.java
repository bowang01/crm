package nz.co.fernwork.crm.activities.activity;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a lead soft-deletes its activities with the lead's deletedAt, also those colleagues wrote (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteActivitiesLeadDeletionListener implements LeadDeletionListener {

    private final ActivityRepository activityRepository;
    private final CurrentUser currentUser;

    SoftDeleteActivitiesLeadDeletionListener(ActivityRepository activityRepository, CurrentUser currentUser) {
        this.activityRepository = activityRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        UUID tenantId = currentUser.requireMember().tenantId();
        activityRepository.deleteForLead(tenantId, leadId, deletedAt);
    }
}
