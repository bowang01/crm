package nz.co.fernwork.crm.activities.meeting;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Winning a lead links its meetings to the new project as well, whoever holds them. */
@Component
class LinkMeetingsLeadWonListener implements LeadWonListener {

    private final MeetingRepository meetingRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    LinkMeetingsLeadWonListener(MeetingRepository meetingRepository, CurrentUser currentUser, Clock clock) {
        this.meetingRepository = meetingRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadWon(UUID leadId, UUID projectId) {
        meetingRepository.linkToProject(currentUser.requireMember().tenantId(), leadId, projectId, clock.instant());
    }
}
