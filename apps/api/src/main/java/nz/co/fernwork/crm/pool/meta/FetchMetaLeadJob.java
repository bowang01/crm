package nz.co.fernwork.crm.pool.meta;

import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.pool.PlatformLead;
import nz.co.fernwork.crm.pool.PoolIntakeService;
import nz.co.fernwork.crm.pool.PoolIntakeService.PlatformLeadResult;
import nz.co.fernwork.crm.pool.meta.MetaPageService.LeadAccess;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient;
import nz.co.fernwork.crm.pool.meta.provider.MetaClient.MetaLead;
import nz.co.fernwork.crm.pool.meta.provider.MetaException;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.scheduling.JobScheduler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Fetches one Meta lead the webhook announced and puts it in the pool of the Page's source for the lead's platform,
 * Facebook or Instagram (docs/adr/0013-lead-ad-intake.md); a lead of a platform without a source is skipped. The job
 * carries the tenant, the Page row and the lead id. Meta is called outside any transaction. Safe to repeat: a lead the
 * source already has is not stored again. A token Meta refuses marks the Page NEEDS_RECONNECT; trouble that may pass
 * is retried by JobRunr. Logs hold ids only.
 */
@Component
public class FetchMetaLeadJob {

    private static final Logger LOG = LoggerFactory.getLogger(FetchMetaLeadJob.class);

    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final MetaPageService metaPageService;
    private final MetaClient metaClient;
    private final PoolIntakeService poolIntakeService;

    FetchMetaLeadJob(
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            MetaPageService metaPageService,
            MetaClient metaClient,
            PoolIntakeService poolIntakeService) {
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.metaPageService = metaPageService;
        this.metaClient = metaClient;
        this.poolIntakeService = poolIntakeService;
    }

    void enqueue(UUID tenantId, UUID pageRowId, String leadgenId) {
        jobScheduler.enqueue(() -> fetch(tenantId, pageRowId, leadgenId));
    }

    @Job(name = "Fetch a Meta lead", retries = 5)
    public void fetch(UUID tenantId, UUID pageRowId, String leadgenId) {
        Optional<LeadAccess> access =
                tenantTransactionRunner.inTenant(tenantId, () -> metaPageService.accessFor(pageRowId));
        if (access.isEmpty()) {
            LOG.info("Meta lead {} skipped: page row {} does not take leads", leadgenId, pageRowId);
            return;
        }
        MetaLead lead;
        try {
            lead = metaClient.fetchLead(leadgenId, access.get().pageToken());
        } catch (MetaException e) {
            if (e.authFailed()) {
                tenantTransactionRunner.inTenant(tenantId, () -> {
                    metaPageService.markNeedsReconnect(pageRowId);
                    return null;
                });
                LOG.warn("Meta lead {} not fetched: the token of page row {} was refused", leadgenId, pageRowId);
                return;
            }
            if (e.retryable()) {
                throw e;
            }
            LOG.warn("Meta lead {} not fetched (code {})", leadgenId, e.code());
            return;
        }
        Optional<PlatformLead> platformLead = PlatformLead.of(MetaLeads.toSent(lead));
        if (platformLead.isEmpty()) {
            LOG.info("Meta lead {} skipped: no email or phone", leadgenId);
            return;
        }
        boolean instagram = MetaLeads.fromInstagram(lead);
        Optional<UUID> source = access.get().sourceFor(instagram);
        if (source.isEmpty()) {
            LOG.info(
                    "Meta lead {} skipped: page row {} takes no {} leads",
                    leadgenId,
                    pageRowId,
                    instagram ? "Instagram" : "Facebook");
            return;
        }
        UUID sourceId = source.get();
        PlatformLeadResult result = poolIntakeService.storePlatformLeadInTenant(tenantId, sourceId, platformLead.get());
        LOG.info("Meta lead {} for source {}: {}", leadgenId, sourceId, result);
    }
}
