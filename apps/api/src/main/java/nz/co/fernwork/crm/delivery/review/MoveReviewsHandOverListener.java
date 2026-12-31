package nz.co.fernwork.crm.delivery.review;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.HandOverListener;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * A handed-over project takes its review to the new owner, who is then the one told when the customer answers
 * (docs/domain-model.md, "Handing over"). Customers and leads have no reviews of their own.
 */
@Component
class MoveReviewsHandOverListener implements HandOverListener {

    private final ReviewRepository reviewRepository;
    private final CurrentUser currentUser;
    private final Clock clock;

    MoveReviewsHandOverListener(ReviewRepository reviewRepository, CurrentUser currentUser, Clock clock) {
        this.reviewRepository = reviewRepository;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void handedOver(
            UUID customerId,
            Optional<UUID> leadId,
            Optional<UUID> projectId,
            Optional<UUID> oldOwnerId,
            UUID newOwnerId,
            Optional<UUID> newTeamId,
            Optional<String> note,
            boolean announce) {
        UUID tenantId = currentUser.requireMember().tenantId();
        projectId.ifPresent(id ->
                reviewRepository.handOverOfProject(tenantId, id, newOwnerId, newTeamId.orElse(null), clock.instant()));
    }
}
