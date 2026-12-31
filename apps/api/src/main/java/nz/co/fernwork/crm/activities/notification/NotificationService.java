package nz.co.fernwork.crm.activities.notification;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.dto.NotificationResponse;
import nz.co.fernwork.crm.activities.notification.dto.UnreadCountResponse;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes in-app notifications, lists them and marks them read. A member only ever reads their own;
 * somebody else's notification is NOT_FOUND.
 */
@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationQueries notificationQueries;
    private final CurrentUser currentUser;
    private final Clock clock;

    NotificationService(
            NotificationRepository notificationRepository,
            NotificationQueries notificationQueries,
            CurrentUser currentUser,
            Clock clock) {
        this.notificationRepository = notificationRepository;
        this.notificationQueries = notificationQueries;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Tells a member about a record, in the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(UUID userId, NotificationType type, NotificationEntityType entityType, UUID entityId) {
        notificationRepository.save(Notification.of(userId, type, entityType, entityId));
    }

    /**
     * The same, unless the member has not yet read such a notice about the record: a stream of replies gives one
     * notice until it is read (docs/adr/0018).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notifyOnce(UUID userId, NotificationType type, NotificationEntityType entityType, UUID entityId) {
        if (!notificationRepository.existsUnread(userId, type, entityId)) {
            notify(userId, type, entityType, entityId);
        }
    }

    /** Tells a member about something that is about no record, in the caller's transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void notify(UUID userId, NotificationType type) {
        notificationRepository.save(Notification.of(userId, type, null, null));
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(boolean unreadOnly, PageParams page) {
        PageResponse<NotificationRow> rows =
                notificationQueries.list(currentUser.requireMember().userId(), unreadOnly, page);
        return new PageResponse<>(
                rows.items().stream().map(NotificationService::toResponse).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount() {
        return new UnreadCountResponse(
                notificationRepository.countUnread(currentUser.requireMember().userId()));
    }

    @Transactional
    public void markRead(UUID id) {
        Notification notification = notificationRepository
                .findOfUser(id, currentUser.requireMember().userId())
                .orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND, "Notification not found"));
        notification.markRead(clock.instant());
    }

    @Transactional
    public void markAllRead() {
        CurrentMember member = currentUser.requireMember();
        notificationRepository.markAllRead(member.tenantId(), member.userId(), clock.instant());
    }

    private static NotificationResponse toResponse(NotificationRow row) {
        return new NotificationResponse(
                row.id(),
                row.type(),
                Optional.ofNullable(row.entityType()),
                Optional.ofNullable(row.entityId()),
                Optional.ofNullable(row.recordName()),
                row.readAt() != null,
                row.createdAt());
    }
}
