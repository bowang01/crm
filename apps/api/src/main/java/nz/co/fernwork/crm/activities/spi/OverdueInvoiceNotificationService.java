package nz.co.fernwork.crm.activities.spi;

import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.NotificationEntityType;
import nz.co.fernwork.crm.activities.notification.NotificationService;
import nz.co.fernwork.crm.activities.notification.NotificationType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Lets the invoicing module tell a project's owner that an invoice is overdue (docs/adr/0009). */
@Service
public class OverdueInvoiceNotificationService {

    private final NotificationService notificationService;

    OverdueInvoiceNotificationService(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /** An INVOICE_OVERDUE notification for the owner, linking to the project. Runs inside the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void invoiceOverdue(UUID ownerId, UUID projectId) {
        notificationService.notify(
                ownerId, NotificationType.INVOICE_OVERDUE, NotificationEntityType.PROJECT, projectId);
    }
}
