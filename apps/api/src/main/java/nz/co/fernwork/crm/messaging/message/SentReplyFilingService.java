package nz.co.fernwork.crm.messaging.message;

import java.util.UUID;
import nz.co.fernwork.crm.activities.spi.MessageActivityService;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Files the replies a conversation got before it had a record (docs/adr/0019) on the record it is linked to: each
 * becomes an EMAIL activity of whoever sent it, dated when it was sent.
 */
@Service
public class SentReplyFilingService {

    /** The most of an email an activity holds. */
    private static final int ACTIVITY_MAX = 10000;

    private final SentMessageRepository sentMessageRepository;
    private final MessageActivityService messageActivityService;

    SentReplyFilingService(SentMessageRepository sentMessageRepository, MessageActivityService messageActivityService) {
        this.sentMessageRepository = sentMessageRepository;
        this.messageActivityService = messageActivityService;
    }

    /** The caller locked the record and the conversation; returns how many replies were filed. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int fileOn(UUID conversationId, WorkRecord record) {
        int filed = 0;
        for (SentMessage message : sentMessageRepository.findAndLockWithoutRecord(conversationId)) {
            String text = message.activityText();
            UUID activityId = messageActivityService.recordSentEmail(
                    record,
                    text.length() > ACTIVITY_MAX ? text.substring(0, ACTIVITY_MAX) : text,
                    message.getCreatedAt(),
                    message.getOwnerId(),
                    message.getTeamId());
            message.fileOn(record.customerId(), record.leadId(), record.projectId(), activityId);
            filed++;
        }
        if (filed > 0) {
            sentMessageRepository.flush();
        }
        return filed;
    }
}
