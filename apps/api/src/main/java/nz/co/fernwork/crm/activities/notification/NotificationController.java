package nz.co.fernwork.crm.activities.notification;

import nz.co.fernwork.crm.activities.notification.dto.UnreadCountResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The member's own notifications. The list and marking as read come with the notification centre. */
@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController {

    private final NotificationService notificationService;

    NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping("/unread-count")
    UnreadCountResponse getUnreadNotificationCount() {
        return notificationService.unreadCount();
    }
}
