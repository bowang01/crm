package nz.co.fernwork.crm.sales.spi;

import java.time.Instant;
import java.util.UUID;

/**
 * Called in the transaction that deletes a lead, after its customer and the lead are locked and the lead
 * is marked. Other modules soft-delete the lead's activities, tasks, meetings, quotes and files with the
 * same deletedAt, also those of colleagues (docs/domain-model.md, "Deleting"). Implemented when those
 * modules exist (Sprint 5, 7 and 9).
 */
public interface LeadDeletionListener {

    void leadDeleted(UUID leadId, Instant deletedAt);
}
