package nz.co.fernwork.crm.sales.spi;

import java.time.Instant;
import java.util.UUID;

/**
 * Called in the transaction that deletes a customer, after the customer row is locked and marked. Other
 * modules soft-delete their rows of the customer that do not belong to a lead, with the same deletedAt
 * (docs/domain-model.md, "Deleting"). The activities module implements it when it exists.
 */
public interface CustomerDeletionListener {

    void customerDeleted(UUID customerId, Instant deletedAt);
}
