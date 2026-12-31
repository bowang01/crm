package nz.co.fernwork.crm.delivery.review;

import java.util.UUID;
import nz.co.fernwork.crm.settings.spi.ReviewSettingsService;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.tenancy.spi.ActingMemberService;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Asks the customer of a project that just became Completed for a review, when the business turned that on
 * (docs/adr/0010-delivery-wrap-up.md). The job carries the tenant, the project and its owner; the email is written
 * as that owner. Safe to repeat: a project that has a review is skipped. Logs hold ids only.
 */
@Component
public class ReviewRequestJob {

    private static final Logger LOG = LoggerFactory.getLogger(ReviewRequestJob.class);

    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final ReviewSettingsService reviewSettingsService;
    private final ActingMemberService actingMemberService;
    private final ReviewService reviewService;

    ReviewRequestJob(
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            ReviewSettingsService reviewSettingsService,
            ActingMemberService actingMemberService,
            ReviewService reviewService) {
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.reviewSettingsService = reviewSettingsService;
        this.actingMemberService = actingMemberService;
        this.reviewService = reviewService;
    }

    /** Queues the job when the transaction that completed the project commits. */
    void enqueueAfterCommit(UUID tenantId, UUID projectId, UUID ownerId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            jobScheduler.enqueue(() -> ask(tenantId, projectId, ownerId));
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                jobScheduler.enqueue(() -> ask(tenantId, projectId, ownerId));
            }
        });
    }

    @Job(name = "Ask a customer for a review", retries = 2)
    public void ask(UUID tenantId, UUID projectId, UUID ownerId) {
        boolean wanted = tenantTransactionRunner.inTenant(tenantId, reviewSettingsService::autoRequest);
        if (!wanted) {
            return;
        }
        boolean owned = actingMemberService
                .runAs(tenantId, ownerId, () -> reviewService.requestAutomatically(projectId))
                .isPresent();
        if (!owned) {
            LOG.info("Review request for project {} skipped: the owner is not an active member", projectId);
        }
    }
}
