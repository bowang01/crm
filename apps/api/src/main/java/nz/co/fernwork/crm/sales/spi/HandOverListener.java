package nz.co.fernwork.crm.sales.spi;

import java.util.Optional;
import java.util.UUID;

/**
 * Called in the transaction that hands a customer, lead or project over, after its owner changed. Other modules move
 * the open work of the old owner on that record to the new owner (open tasks, planned meetings), write the
 * hand-over note and tell the new owner (docs/domain-model.md, "Handing over"). Done work stays.
 */
public interface HandOverListener {

    /**
     * @param customerId the customer the record belongs to
     * @param leadId the lead handed over; empty when the customer itself or a project was handed over
     * @param projectId the project handed over; empty when the customer itself or a lead was handed over
     * @param oldOwnerId whose open work moves; empty for an Enquiry only customer, which had no owner
     * @param announce whether to write the note and tell the new owner; false for the leads that move along
     *     with their customer, which are covered by the customer's own note
     */
    void handedOver(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<UUID> oldOwnerId,
            UUID newOwnerId,
            Optional<UUID> newTeamId,
            Optional<String> note,
            boolean announce);
}
