package nz.co.fernwork.crm.activities.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.BaseEntity;

/** An in-app message for one user. Only the recipient sees it. */
@Entity
@Table(name = "notifications")
public class Notification extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 30)
    private NotificationType type;

    @Enumerated(EnumType.STRING)
    @Column(name = "entity_type", updatable = false, length = 30)
    private NotificationEntityType entityType;

    @Column(name = "entity_id", updatable = false)
    private UUID entityId;

    @Column(name = "read_at")
    private Instant readAt;

    protected Notification() {}

    static Notification of(UUID userId, NotificationType type, NotificationEntityType entityType, UUID entityId) {
        Notification notification = new Notification();
        notification.userId = userId;
        notification.type = type;
        notification.entityType = entityType;
        notification.entityId = entityId;
        return notification;
    }

    /** Marks it read; reading it again keeps the first time. */
    void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }
}
