package nz.co.fernwork.crm.activities.attachment;

import java.time.Clock;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadWonListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Winning a lead links its attachments to the new project as well, also those colleagues uploaded. */
@Component
class LinkAttachmentsLeadWonListener implements LeadWonListener {

    private final AttachmentRepository attachmentRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    LinkAttachmentsLeadWonListener(AttachmentRepository attachmentRepository, CurrentUser currentUser, Clock clock) {
        this.attachmentRepository = attachmentRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadWon(UUID leadId, UUID projectId) {
        attachmentRepository.linkToProject(currentUser.requireMember().tenantId(), leadId, projectId, clock.instant());
    }
}
