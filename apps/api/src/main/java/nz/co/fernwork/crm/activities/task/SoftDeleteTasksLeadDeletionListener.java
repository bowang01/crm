package nz.co.fernwork.crm.activities.task;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a lead soft-deletes its tasks with the lead's deletedAt, also those colleagues own (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteTasksLeadDeletionListener implements LeadDeletionListener {

    private final TaskRepository taskRepository;
    private final CurrentUser currentUser;

    SoftDeleteTasksLeadDeletionListener(TaskRepository taskRepository, CurrentUser currentUser) {
        this.taskRepository = taskRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadDeleted(UUID leadId, Instant deletedAt) {
        UUID tenantId = currentUser.requireMember().tenantId();
        taskRepository.deleteForLead(tenantId, leadId, deletedAt);
    }
}
