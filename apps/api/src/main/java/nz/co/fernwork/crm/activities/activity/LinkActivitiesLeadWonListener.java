package nz.co.fernwork.crm.activities.activity;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Winning a lead links its activities to the new project as well, also those colleagues wrote. */
@Component
class LinkActivitiesLeadWonListener implements LeadWonListener {

    private final ActivityRepository activityRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    LinkActivitiesLeadWonListener(ActivityRepository activityRepository, CurrentUser currentUser, Clock clock) {
        this.activityRepository = activityRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadWon(UUID leadId, UUID projectId) {
        activityRepository.linkToProject(currentUser.requireMember().tenantId(), leadId, projectId, clock.instant());
    }
}
