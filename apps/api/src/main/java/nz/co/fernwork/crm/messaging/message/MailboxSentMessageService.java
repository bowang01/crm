package nz.co.fernwork.crm.messaging.message;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What the mailbox sync needs to know about the email the CRM sent (docs/adr/0018). */
@Service
public class MailboxSentMessageService {

    private final SentMessageRepository sentMessageRepository;

    MailboxSentMessageService(SentMessageRepository sentMessageRepository) {
        this.sentMessageRepository = sentMessageRepository;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isSent(String internetMessageId) {
        return sentMessageRepository.existsByInternetMessageId(internetMessageId);
    }

    /** Marks the sent messages a delivery report names as bounced; returns how many there were. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int bounced(List<String> internetMessageIds) {
        if (internetMessageIds.isEmpty()) {
            return 0;
        }
        List<SentMessage> found = sentMessageRepository.findByInternetMessageIdIn(internetMessageIds).stream()
                .filter(SentMessage::sentThroughMailbox)
                .toList();
        found.forEach(SentMessage::markBounced);
        return found.size();
    }
}
