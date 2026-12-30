package nz.co.fernwork.crm.activities.spi;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.activities.activity.ActivityService;
import nz.co.fernwork.crm.activities.activity.ActivityType;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets the messaging and inbox modules save an email or SMS as an activity on a record
 * (docs/adr/0007-email-sms-and-inbox.md). The caller has locked the record already.
 */
@Service
public class MessageActivityService {

    private final ActivityService activityService;

    MessageActivityService(ActivityService activityService) {
        this.activityService = activityService;
    }

    /** Writes an EMAIL activity dated now, by the signed-in member; returns its id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordEmail(WorkRecord record, String content) {
        return activityService.recordMessage(record, ActivityType.EMAIL, content);
    }

    /** Writes an EMAIL activity dated when the mail arrived, by the signed-in member (saved from the inbox). */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordReceivedEmail(WorkRecord record, String content, Instant receivedAt) {
        return activityService.recordReceivedMessage(record, content, receivedAt);
    }

    /** Files a reply to a sent message as an EMAIL activity of whoever sent it, with nobody signed in. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordReply(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            UUID ownerId,
            Optional<UUID> teamId,
            String content,
            Instant receivedAt) {
        return activityService.recordReplyReceived(customerId, leadId, projectId, ownerId, teamId, content, receivedAt);
    }

    /** An email sent before its conversation had a record, filed now for its sender (docs/adr/0019). */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordSentEmail(
            WorkRecord record, String content, Instant sentAt, UUID senderId, Optional<UUID> senderTeamId) {
        return activityService.recordSentMessage(record, content, sentAt, senderId, senderTeamId);
    }

    /** Writes an SMS activity dated now, by the signed-in member; returns its id. */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID recordSms(WorkRecord record, String content) {
        return activityService.recordMessage(record, ActivityType.SMS, content);
    }
}
