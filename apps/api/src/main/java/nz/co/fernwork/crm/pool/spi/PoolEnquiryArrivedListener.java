package nz.co.fernwork.crm.pool.spi;

import java.util.UUID;

/**
 * Told after a new enquiry of a source with automatic assignment was committed
 * (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md). Called outside any transaction and without a
 * session; the implementation runs its own work for the tenant and must not throw: the enquiry then simply waits in
 * the pool.
 */
public interface PoolEnquiryArrivedListener {

    void enquiryArrived(UUID tenantId, UUID enquiryId, UUID assignToUserId);
}
