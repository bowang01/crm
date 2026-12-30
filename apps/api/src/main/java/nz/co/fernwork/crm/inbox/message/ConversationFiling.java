package nz.co.fernwork.crm.inbox.message;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MessageActivityService;
import nz.co.fernwork.crm.messaging.spi.InboxConversationService;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener.NewLead;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Links a conversation to a record and files every received message in it as an EMAIL activity there, dated when it
 * arrived (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). The caller has locked the customer and the
 * lead or project; this locks the conversation, then its messages. CONFLICT when it is linked already.
 */
@Component
class ConversationFiling {

    /** The most of a mail an activity holds. */
    private static final int ACTIVITY_MAX = 10000;

    private final InboxConversationService inboxConversationService;
    private final InboxMessageRepository inboxMessageRepository;
    private final MessageActivityService messageActivityService;
    private final Clock clock;

    ConversationFiling(
            InboxConversationService inboxConversationService,
            InboxMessageRepository inboxMessageRepository,
            MessageActivityService messageActivityService,
            Clock clock) {
        this.inboxConversationService = inboxConversationService;
        this.inboxMessageRepository = inboxMessageRepository;
        this.messageActivityService = messageActivityService;
        this.clock = clock;
    }

    /** linkedBy: the member who chose the record; empty for automatic assignment. savedBy: who files the mail. */
    @Transactional(propagation = Propagation.MANDATORY)
    void linkAndFile(UUID conversationId, WorkRecord record, Optional<UUID> linkedBy, UUID savedBy) {
        inboxConversationService.link(conversationId, record, linkedBy);
        Instant now = clock.instant();
        // Mail written in the business mailbox (OUT) is shown in the conversation only, not filed as an activity
        for (InboxMessage message : inboxMessageRepository.findAndLockUnfiledByConversationId(conversationId)) {
            UUID activityId =
                    messageActivityService.recordReceivedEmail(record, activityText(message), message.getReceivedAt());
            message.saveTo(record.customerId(), record.leadId(), record.projectId(), activityId, savedBy, now);
        }
        inboxMessageRepository.flush();
    }

    /**
     * A new lead as the record to file on, built from what the lead service gives: the lead may be a colleague's
     * the member cannot open (made for them).
     */
    static WorkRecord recordOf(NewLead lead) {
        return new WorkRecord(
                lead.customerId(),
                Optional.of(lead.leadId()),
                Optional.empty(),
                lead.name(),
                Optional.of(lead.ownerId()),
                lead.ownerTeamId());
    }

    /** The first line is the subject, then the text, so the activity reads like the mail. */
    private static String activityText(InboxMessage message) {
        String text = (Optional.ofNullable(message.getSubject()).orElse("") + "\n\n" + message.getBody()).strip();
        return text.length() > ACTIVITY_MAX ? text.substring(0, ACTIVITY_MAX) : text;
    }
}
