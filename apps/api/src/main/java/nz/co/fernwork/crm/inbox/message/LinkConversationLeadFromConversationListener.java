package nz.co.fernwork.crm.inbox.message;

import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadFromConversationListener;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener.NewLead;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A lead made with "Create lead" on a conversation takes it over: the conversation is linked to the lead and its
 * mail filed there (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md).
 */
@Component
class LinkConversationLeadFromConversationListener implements LeadFromConversationListener {

    private final InboxThreadService inboxThreadService;

    LinkConversationLeadFromConversationListener(InboxThreadService inboxThreadService) {
        this.inboxThreadService = inboxThreadService;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadFromConversation(NewLead lead, UUID conversationId) {
        inboxThreadService.linkNewLead(conversationId, ConversationFiling.recordOf(lead));
    }
}
