package nz.co.fernwork.crm.sales.spi;

import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener.NewLead;

/**
 * Called in the transaction that makes a lead from an inbox conversation ("Create lead" on a conversation,
 * docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): the lead takes the conversation over. Done here and
 * not in a second request, because the lead may be made for a colleague the member cannot open. The customer and
 * the lead are locked already; implementations fail (and so roll the lead back) when the member may not read the
 * conversation, when it is linked already, or when it belongs to an open pool enquiry.
 */
public interface LeadFromConversationListener {

    void leadFromConversation(NewLead lead, UUID conversationId);
}
