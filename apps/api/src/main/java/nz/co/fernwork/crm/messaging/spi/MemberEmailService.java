package nz.co.fernwork.crm.messaging.spi;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.messaging.message.SentMessageService;
import nz.co.fernwork.crm.messaging.message.dto.SendEmailRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends a one-to-one email from a project as the current member, like the send form does (docs/adr/0007, 0010): the
 * activity, the daily limit and the reply address all apply. Used by the delivery module for review requests.
 */
@Service
public class MemberEmailService {

    private final SentMessageService sentMessageService;

    MemberEmailService(SentMessageService sentMessageService) {
        this.sentMessageService = sentMessageService;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void sendFromProject(UUID projectId, String to, String subject, String body) {
        sentMessageService.sendEmail(new SendEmailRequest(
                Optional.empty(),
                Optional.empty(),
                Optional.of(projectId),
                to,
                subject,
                Optional.of(body),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty()));
    }
}
