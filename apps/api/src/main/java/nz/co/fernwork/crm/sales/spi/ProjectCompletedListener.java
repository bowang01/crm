package nz.co.fernwork.crm.sales.spi;

import java.util.UUID;

/**
 * Called in the transaction in which a project moves to Completed, after the customer and the project are locked.
 * The delivery module may then ask the customer for a review (docs/adr/0010-delivery-wrap-up.md); it only queues work
 * for after the commit.
 */
public interface ProjectCompletedListener {

    void projectCompleted(UUID projectId, UUID ownerId);
}
