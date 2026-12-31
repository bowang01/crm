package nz.co.fernwork.crm.activities.notification;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener.NewLead;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * An automatically assigned pool enquiry is announced to its new owner (RECORD_ASSIGNED), because nobody made the
 * lead in front of them (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). A claim needs no notice.
 */
@Component
class NotifyLeadFromPoolListener implements LeadFromPoolListener {

    private final NotificationService notificationService;

    NotifyLeadFromPoolListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadFromPool(NewLead lead, Optional<UUID> conversationId, boolean automatic) {
        if (automatic) {
            notificationService.notify(
                    lead.ownerId(), NotificationType.RECORD_ASSIGNED, NotificationEntityType.LEAD, lead.leadId());
        }
    }
}
