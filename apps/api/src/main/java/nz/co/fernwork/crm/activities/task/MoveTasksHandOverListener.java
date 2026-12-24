package nz.co.fernwork.crm.activities.task;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handing a customer, lead or project over gives the open tasks of the old owner on that record to the new
 * owner; done tasks stay (docs/domain-model.md, "Handing over").
 */
@Component
class MoveTasksHandOverListener implements HandOverListener {

    private final TaskRepository taskRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    MoveTasksHandOverListener(TaskRepository taskRepository, CurrentUser currentUser, Clock clock) {
        this.taskRepository = taskRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handedOver(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<UUID> oldOwnerId,
            UUID newOwnerId,
            Optional<UUID> newTeamId,
            Optional<String> note,
            boolean announce) {
        if (oldOwnerId.isEmpty()) {
            return;
        }
        UUID tenantId = currentUser.requireMember().tenantId();
        UUID teamId = newTeamId.orElse(null);
        if (projectId.isPresent()) {
            taskRepository.handOverOfProject(
                    tenantId, projectId.get(), oldOwnerId.get(), newOwnerId, teamId, clock.instant());
        } else if (leadId.isPresent()) {
            taskRepository.handOverOfLead(
                    tenantId, leadId.get(), oldOwnerId.get(), newOwnerId, teamId, clock.instant());
        } else {
            taskRepository.handOverOfCustomer(
                    tenantId, customerId, oldOwnerId.get(), newOwnerId, teamId, clock.instant());
        }
    }
}
