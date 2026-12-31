package nz.co.fernwork.crm.sales.lead;

import java.util.UUID;
import nz.co.fernwork.crm.pool.spi.PoolEnquiryArrivedListener;
import nz.co.fernwork.crm.tenancy.spi.ActingMemberService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Automatic assignment (docs/adr/0011-conversations-mailboxes-and-pool-assignment.md): after a new enquiry of an AUTO
 * source is committed, the lead is made at once, as the member the source assigns to, in a transaction of its own.
 * An inactive or paused member, or any failure, leaves the enquiry in the pool; it is not tried again. Only ids are
 * logged.
 */
@Component
class AutoAssignPoolEnquiryArrivedListener implements PoolEnquiryArrivedListener {

    private static final Logger LOG = LoggerFactory.getLogger(AutoAssignPoolEnquiryArrivedListener.class);

    private final ActingMemberService actingMemberService;
    private final LeadService leadService;

    AutoAssignPoolEnquiryArrivedListener(ActingMemberService actingMemberService, LeadService leadService) {
        this.actingMemberService = actingMemberService;
        this.leadService = leadService;
    }

    @Override
    public void enquiryArrived(UUID tenantId, UUID enquiryId, UUID assignToUserId) {
        try {
            boolean assigned = actingMemberService
                    .runAs(
                            tenantId,
                            assignToUserId,
                            () -> leadService.assignFromPool(enquiryId).orElse(null))
                    .isPresent();
            if (!assigned) {
                LOG.info("Pool enquiry {} waits in the pool: its member is inactive or paused", enquiryId);
            }
        } catch (RuntimeException e) {
            LOG.warn(
                    "Pool enquiry {} waits in the pool: automatic assignment failed ({})",
                    enquiryId,
                    e.getClass().getSimpleName());
        }
    }
}
