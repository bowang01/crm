package nz.co.fernwork.crm.activities.meeting;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a lead soft-deletes its meetings with the lead's deletedAt, also those colleagues hold (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteMeetingsLeadDeletionListener implements LeadDeletionListener {

    private final MeetingRepository meetingRepository;
    private final CurrentUser currentUser;

    SoftDeleteMeetingsLeadDeletionListener(MeetingRepository meetingRepository, CurrentUser currentUser) {
        this.meetingRepository = meetingRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        UUID tenantId = currentUser.requireMember().tenantId();
        meetingRepository.deleteForLead(tenantId, leadId, deletedAt);
    }
}
