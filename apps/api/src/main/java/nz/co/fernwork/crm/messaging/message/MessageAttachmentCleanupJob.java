package nz.co.fernwork.crm.messaging.message;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.jobrunr.scheduling.JobScheduler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Removes, once a day, the files uploaded for an email that was never sent (docs/adr/0018). */
@Component
public class MessageAttachmentCleanupJob {

    private static final int BATCH_SIZE = 200;

    private final JdbcClient jdbcClient;
    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final MessageAttachmentService attachmentService;
    private final Clock clock;

    MessageAttachmentCleanupJob(
            JdbcClient jdbcClient,
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            MessageAttachmentService attachmentService,
            Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.attachmentService = attachmentService;
        this.clock = clock;
    }

    /** Queues one run for every tenant with old unsent uploads. */
    @Recurring(id = "message-attachment-cleanup", cron = "30 3 * * *")
    @Job(name = "Find the tenants with unsent email files")
    public void queueCleanup() {
        for (UUID tenantId : tenantsWithUnsentFiles()) {
            jobScheduler.enqueue(() -> cleanUp(tenantId));
        }
    }

    /** Removes the old unsent uploads of one tenant, a batch at a time. */
    @Job(name = "Remove the unsent email files of one tenant")
    public void cleanUp(UUID tenantId) {
        int removed;
        do {
            removed = tenantTransactionRunner.inTenant(tenantId, () -> attachmentService.removeUnsent(BATCH_SIZE));
        } while (removed == BATCH_SIZE);
    }

    /**
     * Reviewed exception (docs/architecture.md): plain SQL across all tenants, because the job has no tenant
     * yet. It reads tenant ids only; each tenant's rows are read later with the tenant condition.
     */
    List<UUID> tenantsWithUnsentFiles() {
        return jdbcClient
                .sql("""
                        select distinct tenant_id from message_attachments
                        where sent_message_id is null and deleted_at is null and created_at < :before
                          and tenant_id in (select id from tenants where deleted_at is null)
                        """)
                .param(
                        "before",
                        clock.instant()
                                .minus(MessageAttachmentService.UNSENT_KEPT)
                                .atOffset(ZoneOffset.UTC))
                .query(UUID.class)
                .list();
    }
}
