package nz.co.fernwork.crm.sales.spi;

import java.util.Optional;
import java.util.UUID;

/**
 * Called in the transaction that makes a lead from a pool enquiry, after the enquiry is marked taken
 * (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): through the new-lead form, by claiming it in one
 * click, or by automatic assignment (automatic true: nobody made the lead in front of its owner). conversationId is
 * the shared-inbox conversation of platform mail, which the lead takes over. The customer and the lead are locked
 * already; the lead may be a colleague's the member cannot open (made for them), so implementations use what is given
 * here, not the member's scope. They flush what they write.
 */
public interface LeadFromPoolListener {

    /** The new lead with its customer, owner and the owner's team. */
    record NewLead(UUID customerId, UUID leadId, String name, UUID ownerId, Optional<UUID> ownerTeamId) {}

    void leadFromPool(NewLead lead, Optional<UUID> conversationId, boolean automatic);
}
