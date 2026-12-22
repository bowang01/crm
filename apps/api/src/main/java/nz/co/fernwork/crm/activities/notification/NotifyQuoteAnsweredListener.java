package nz.co.fernwork.crm.activities.notification;

import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.QuoteAnsweredListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Tells the member in charge that a customer answered a quote online. */
@Component
class NotifyQuoteAnsweredListener implements QuoteAnsweredListener {

    private final NotificationService notificationService;

    NotifyQuoteAnsweredListener(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void quoteAnswered(UUID recipientUserId, boolean accepted, boolean recordIsLead, UUID recordId) {
        notificationService.notify(
                recipientUserId,
                accepted ? NotificationType.QUOTE_ACCEPTED : NotificationType.QUOTE_DECLINED,
                recordIsLead ? NotificationEntityType.LEAD : NotificationEntityType.PROJECT,
                recordId);
    }
}
