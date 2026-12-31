package nz.co.fernwork.crm.activities.meeting;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a customer soft-deletes its meetings that belong to no lead, with the customer's deletedAt (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteMeetingsCustomerDeletionListener implements CustomerDeletionListener {

    private final MeetingRepository meetingRepository;
    private final CurrentUser currentUser;

    SoftDeleteMeetingsCustomerDeletionListener(MeetingRepository meetingRepository, CurrentUser currentUser) {
        this.meetingRepository = meetingRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        UUID tenantId = currentUser.requireMember().tenantId();
        meetingRepository.deleteForCustomer(tenantId, customerId, deletedAt);
    }
}
