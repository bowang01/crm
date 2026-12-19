package nz.co.fernwork.crm.activities.task;

import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerDeletionListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Deleting a customer soft-deletes its tasks that belong to no lead, with the customer's deletedAt (docs/domain-model.md, "Deleting"). */
@Component
class SoftDeleteTasksCustomerDeletionListener implements CustomerDeletionListener {

    private final TaskRepository taskRepository;
    private final CurrentUser currentUser;

    SoftDeleteTasksCustomerDeletionListener(TaskRepository taskRepository, CurrentUser currentUser) {
        this.taskRepository = taskRepository;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void customerDeleted(UUID customerId, Instant deletedAt) {
        UUID tenantId = currentUser.requireMember().tenantId();
        taskRepository.deleteForCustomer(tenantId, customerId, deletedAt);
    }
}
