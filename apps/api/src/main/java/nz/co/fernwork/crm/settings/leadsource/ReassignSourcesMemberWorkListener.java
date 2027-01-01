package nz.co.fernwork.crm.settings.leadsource;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.tenancy.spi.MemberWorkListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A website or platform source that gives its enquiries at once to a member who is deactivated gives them to the
 * successor from then on (docs/adr/0023), so new enquiries do not stop.
 */
@Component
@Order(MemberWorkListener.FOLLOWING_RECORDS)
class ReassignSourcesMemberWorkListener implements MemberWorkListener {

    private final LeadSourceRepository leadSourceRepository;
    private final Clock clock;

    ReassignSourcesMemberWorkListener(LeadSourceRepository leadSourceRepository, Clock clock) {
        this.leadSourceRepository = leadSourceRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deactivated(UUID tenantId, UUID userId, UUID successorId, Optional<UUID> successorTeamId) {
        leadSourceRepository.reassign(tenantId, userId, successorId, clock.instant());
    }
}
