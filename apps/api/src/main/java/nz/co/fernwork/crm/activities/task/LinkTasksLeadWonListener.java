package nz.co.fernwork.crm.activities.task;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Winning a lead links its tasks to the new project as well, whoever owns them. */
@Component
class LinkTasksLeadWonListener implements LeadWonListener {

    private final TaskRepository taskRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    LinkTasksLeadWonListener(TaskRepository taskRepository, CurrentUser currentUser, Clock clock) {
        this.taskRepository = taskRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadWon(UUID leadId, UUID projectId) {
        taskRepository.linkToProject(currentUser.requireMember().tenantId(), leadId, projectId, clock.instant());
    }
}
