package nz.co.fernwork.crm.activities.notification;

import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface NotificationRepository extends Repository<Notification, UUID> {

    Notification save(Notification notification);

    /** The unread notifications of one user. */
    @Query("select count(notification) from Notification notification"
            + " where notification.userId = :userId and notification.readAt is null")
    long countUnread(UUID userId);
}
