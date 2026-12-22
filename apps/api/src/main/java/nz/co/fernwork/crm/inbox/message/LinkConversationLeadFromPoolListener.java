package nz.co.fernwork.crm.inbox.message;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener;
import nz.co.fernwork.crm.sales.spi.LeadFromPoolListener.NewLead;
import nz.co.fernwork.crm.sales.spi.WorkRecordService.WorkRecord;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A lead made from a platform-mail enquiry takes over the enquiry's conversation: it is linked to the lead, so it
 * becomes the owner's (Assigned to me), and its mail is filed on the lead
 * (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). The lead was made for its owner by whoever is signed
 * in (or acting), who may not be able to open it, so the record is built from what the lead service gives.
 */
@Component
class LinkConversationLeadFromPoolListener implements LeadFromPoolListener {

    private final ConversationFiling conversationFiling;
    private final InboxThreadQueries inboxThreadQueries;
    private final CurrentUser currentUser;

    LinkConversationLeadFromPoolListener(
            ConversationFiling conversationFiling, InboxThreadQueries inboxThreadQueries, CurrentUser currentUser) {
        this.conversationFiling = conversationFiling;
        this.inboxThreadQueries = inboxThreadQueries;
        this.currentUser = currentUser;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void leadFromPool(NewLead lead, Optional<UUID> conversationId, boolean automatic) {
        // The inbox refuses to link or delete a conversation in the pool; should one still be gone or linked, the
        // lead is kept and the mail stays where it is
        boolean free = conversationId
                .flatMap(inboxThreadQueries::find)
                .filter(row -> !row.linked())
                .isPresent();
        if (!free) {
            return;
        }
        UUID memberId = currentUser.requireMember().userId();
        WorkRecord record = ConversationFiling.recordOf(lead);
        conversationFiling.linkAndFile(
                conversationId.get(), record, automatic ? Optional.empty() : Optional.of(memberId), memberId);
    }
}
