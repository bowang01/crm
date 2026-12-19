package nz.co.fernwork.crm.activities.notification;

import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.dto.UnreadCountResponse;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes in-app notifications (the notification centre comes in Sprint 8) and counts the unread ones of the
 * member. A member only ever reads their own.
 */
@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final CurrentUser currentUser;

    NotificationService(NotificationRepository notificationRepository, CurrentUser currentUser) {
        this.notificationRepository = notificationRepository;
        this.currentUser = currentUser;
    }

    /** Tells a member about a record, in the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(UUID userId, NotificationType type, NotificationEntityType entityType, UUID entityId) {
        notificationRepository.save(Notification.of(userId, type, entityType, entityId));
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount() {
        return new UnreadCountResponse(
                notificationRepository.countUnread(currentUser.requireMember().userId()));
    }
}
