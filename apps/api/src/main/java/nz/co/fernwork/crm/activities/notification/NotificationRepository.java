package nz.co.fernwork.crm.activities.notification;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface NotificationRepository extends Repository<Notification, UUID> {

    Notification save(Notification notification);

    /** One notification of one user; somebody else's is not found. */
    @Query("select notification from Notification notification"
            + " where notification.id = :id and notification.userId = :userId")
    Optional<Notification> findOfUser(UUID id, UUID userId);

    /** Whether the user has an unread notification of this type about this record. */
    @Query("select count(notification) > 0 from Notification notification"
            + " where notification.userId = :userId and notification.type = :type"
            + " and notification.entityId = :entityId and notification.readAt is null")
    boolean existsUnread(UUID userId, NotificationType type, UUID entityId);

    /** The unread notifications of one user. */
    @Query("select count(notification) from Notification notification"
            + " where notification.userId = :userId and notification.readAt is null")
    long countUnread(UUID userId);

    /** Marks every unread notification of one user as read. Native, so it increases the version itself. */
    @Modifying
    @Query(value = """
            update notifications set read_at = :now, updated_at = :now, version = version + 1
            where tenant_id = :tenantId and user_id = :userId and read_at is null and deleted_at is null
            """, nativeQuery = true)
    int markAllRead(UUID tenantId, UUID userId, Instant now);
}
