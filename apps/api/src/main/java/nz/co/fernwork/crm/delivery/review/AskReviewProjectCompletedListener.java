package nz.co.fernwork.crm.delivery.review;

import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.ProjectCompletedListener;
import nz.co.fernwork.crm.shared.persistence.TenantContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** A project became Completed: queue the review request for after the commit. The job checks the business's choice. */
@Component
class AskReviewProjectCompletedListener implements ProjectCompletedListener {

    private final ReviewRequestJob reviewRequestJob;

    AskReviewProjectCompletedListener(ReviewRequestJob reviewRequestJob) {
        this.reviewRequestJob = reviewRequestJob;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void projectCompleted(UUID projectId, UUID ownerId) {
        reviewRequestJob.enqueueAfterCommit(TenantContext.currentTenant().orElseThrow(), projectId, ownerId);
    }
}
