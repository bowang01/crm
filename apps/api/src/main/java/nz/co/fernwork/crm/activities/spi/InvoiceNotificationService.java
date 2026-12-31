package nz.co.fernwork.crm.activities.spi;

import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.NotificationEntityType;
import nz.co.fernwork.crm.activities.notification.NotificationService;
import nz.co.fernwork.crm.activities.notification.NotificationType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets the invoicing module tell a project's owner that an invoice is overdue or paid (docs/adr/0009), and the
 * members who manage settings that invoices are no longer updated from Xero (docs/adr/0015).
 */
@Service
public class InvoiceNotificationService {

    private final NotificationService notificationService;

    InvoiceNotificationService(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /** An INVOICE_OVERDUE notification for the owner, linking to the project. Runs inside the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void invoiceOverdue(UUID ownerId, UUID projectId) {
        notificationService.notify(
                ownerId, NotificationType.INVOICE_OVERDUE, NotificationEntityType.PROJECT, projectId);
    }

    /** An INVOICE_PAID notification for the owner, linking to the project. Runs inside the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void invoicePaid(UUID ownerId, UUID projectId) {
        notificationService.notify(ownerId, NotificationType.INVOICE_PAID, NotificationEntityType.PROJECT, projectId);
    }

    /** One XERO_SYNC_FAILING notification, about no record, for each of these members. Runs inside the tenant. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void xeroSyncFailing(List<UUID> userIds) {
        userIds.forEach(userId -> notificationService.notify(userId, NotificationType.XERO_SYNC_FAILING));
    }
}
