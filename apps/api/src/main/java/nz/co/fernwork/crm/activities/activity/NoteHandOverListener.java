package nz.co.fernwork.crm.activities.activity;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.notification.NotificationEntityType;
import nz.co.fernwork.crm.activities.notification.NotificationService;
import nz.co.fernwork.crm.activities.notification.NotificationType;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A hand-over is saved as a note on the record, with the member's own words, and the new owner is told
 * (docs/domain-model.md, "Handing over"). Nobody is told about handing something to themselves.
 */
@Component
class NoteHandOverListener implements HandOverListener {

    private final ActivityRepository activityRepository;
    private final ActivityQueries activityQueries;
    private final NotificationService notificationService;
    private final CurrentUser currentUser;
    private final Clock clock;

    NoteHandOverListener(
            ActivityRepository activityRepository,
            ActivityQueries activityQueries,
            NotificationService notificationService,
            CurrentUser currentUser,
            Clock clock) {
        this.activityRepository = activityRepository;
        this.activityQueries = activityQueries;
        this.notificationService = notificationService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handedOver(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<UUID> oldOwnerId,
            UUID newOwnerId,
            Optional<UUID> newTeamId,
            Optional<String> note,
            boolean announce) {
        if (!announce) {
            return;
        }
        CurrentMember member = currentUser.requireMember();
        String name = activityQueries.userName(newOwnerId).orElse("a colleague");
        String content =
                "Handed over to " + name + note.map(text -> ": " + text).orElse("");
        var now = clock.instant();
        activityRepository.save(Activity.record(
                customerId,
                leadId,
                projectId,
                ActivityType.NOTE,
                content,
                now,
                Optional.empty(),
                now,
                member.userId(),
                member.teamId()));
        activityRepository.flush();
        if (newOwnerId.equals(member.userId())) {
            return;
        }
        if (projectId.isPresent()) {
            notificationService.notify(
                    newOwnerId, NotificationType.RECORD_ASSIGNED, NotificationEntityType.PROJECT, projectId.get());
        } else {
            notificationService.notify(
                    newOwnerId,
                    NotificationType.RECORD_ASSIGNED,
                    leadId.isPresent() ? NotificationEntityType.LEAD : NotificationEntityType.CUSTOMER,
                    leadId.orElse(customerId));
        }
    }
}
