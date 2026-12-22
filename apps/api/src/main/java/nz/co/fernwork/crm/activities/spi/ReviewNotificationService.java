package nz.co.fernwork.crm.activities.spi;

import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.NotificationEntityType;
import nz.co.fernwork.crm.activities.notification.NotificationService;
import nz.co.fernwork.crm.activities.notification.NotificationType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Tells the owner of a project that the customer answered the review request (docs/adr/0010-delivery-wrap-up.md). */
@Service
public class ReviewNotificationService {

    private final NotificationService notificationService;

    ReviewNotificationService(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void reviewReceived(UUID ownerId, UUID projectId) {
        notificationService.notify(
                ownerId, NotificationType.REVIEW_RECEIVED, NotificationEntityType.PROJECT, projectId);
    }
}
