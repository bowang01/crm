package nz.co.fernwork.crm.activities.activity;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a customer soft-deletes its activities that belong to no lead, with the customer's deletedAt (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteActivitiesCustomerDeletionListener implements CustomerDeletionListener {

    private final ActivityRepository activityRepository;
    private final CurrentUser currentUser;

    SoftDeleteActivitiesCustomerDeletionListener(ActivityRepository activityRepository, CurrentUser currentUser) {
        this.activityRepository = activityRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        UUID tenantId = currentUser.requireMember().tenantId();
        activityRepository.deleteForCustomer(tenantId, customerId, deletedAt);
    }
}
