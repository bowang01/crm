package nz.co.fernwork.crm.campaigns.campaign;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.segment.SegmentService;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.annotations.Recurring;
import org.jobrunr.scheduling.JobScheduler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class CampaignDispatchJob {
    private final JdbcClient jdbcClient;
    private final JobScheduler jobScheduler;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final CampaignRepository campaignRepository;
    private final CampaignRecipientRepository campaignRecipientRepository;
    private final SegmentService segmentService;
    private final MemberLookupService memberLookupService;
    private final TenantProfileService tenantProfileService;
    private final CampaignSendJob campaignSendJob;
    private final Clock clock;

    CampaignDispatchJob(
            JdbcClient jdbcClient,
            JobScheduler jobScheduler,
            TenantTransactionRunner tenantTransactionRunner,
            CampaignRepository campaignRepository,
            CampaignRecipientRepository campaignRecipientRepository,
            SegmentService segmentService,
            MemberLookupService memberLookupService,
            TenantProfileService tenantProfileService,
            CampaignSendJob campaignSendJob,
            Clock clock) {
        this.jdbcClient = jdbcClient;
        this.jobScheduler = jobScheduler;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.campaignRepository = campaignRepository;
        this.campaignRecipientRepository = campaignRecipientRepository;
        this.segmentService = segmentService;
        this.memberLookupService = memberLookupService;
        this.tenantProfileService = tenantProfileService;
        this.campaignSendJob = campaignSendJob;
        this.clock = clock;
    }

    /** Reviewed exception: read tenant IDs only. Each tenant's work is performed by its own job. */
    @Recurring(id = "campaign-dispatch", cron = "* * * * *")
    @Job(name = "Find businesses with due campaign work")
    public void queueTenants() {
        var now = clock.instant().atOffset(ZoneOffset.UTC);
        List<UUID> tenants =
                jdbcClient.sql("""
                select t.id from tenants t
                where t.deleted_at is null and t.status <> 'SUSPENDED' and (
                    exists (select 1 from campaigns c where c.tenant_id = t.id and c.deleted_at is null
                        and c.status = 'SCHEDULED' and c.next_send_at <= :now)
                    or exists (select 1 from campaign_recipients r where r.tenant_id = t.id and r.deleted_at is null
                        and r.status in ('QUEUED', 'SENDING')))
                """).param("now", now).query(UUID.class).list();
        for (UUID tenantId : tenants) {
            jobScheduler.enqueue(() -> dispatch(tenantId));
        }
    }

    @Job(name = "Prepare and queue a business's campaigns")
    public void dispatch(UUID tenantId) {
        for (UUID campaignId : dueCampaigns(tenantId)) {
            tenantTransactionRunner.inTenant(tenantId, () -> {
                campaignRepository.lock(campaignId).ifPresent(campaign -> prepare(campaign, tenantId));
                return null;
            });
        }
        // The recipient rows are the durable queue. A later scan can publish a row if enqueue failed
        // after the transaction committed. JobRunr's supplied ID is the recipient's own unique ID.
        for (UUID recipientId : pending(tenantId)) {
            jobScheduler.enqueue(recipientId, () -> campaignSendJob.send(tenantId, recipientId));
        }
    }

    private List<UUID> dueCampaigns(UUID tenantId) {
        return jdbcClient
                .sql("""
                select id from campaigns where tenant_id = :tenant and deleted_at is null
                    and status = 'SCHEDULED' and next_send_at <= :now
                order by next_send_at, id limit 100
                """)
                .param("tenant", tenantId)
                .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                .query(UUID.class)
                .list();
    }

    private void prepare(Campaign campaign, UUID tenantId) {
        var now = clock.instant();
        var due = campaign.nextSendAt().filter(occurrence -> !occurrence.isAfter(now));
        if (campaign.status() != CampaignStatus.SCHEDULED || due.isEmpty()) {
            return;
        }
        var owner = memberLookupService.findCampaignOwner(campaign.getOwnerId().orElseThrow());
        if (owner.isEmpty()) {
            campaign.pause();
            return;
        }
        var access = owner.get();
        ZoneId zone = ZoneId.of(tenantProfileService.current().timeZone());
        for (var match : segmentService.campaignMatches(
                campaign.getId(),
                campaign.segmentId(),
                tenantId,
                access.userId(),
                access.teamId(),
                access.scope(),
                now,
                zone)) {
            campaignRecipientRepository.save(new CampaignRecipient(
                    campaign.getId(), match.customerId(), due.get(), match.anchorAt(), match.address()));
        }
        campaign.queued(now, zone);
    }

    private List<UUID> pending(UUID tenantId) {
        return tenantTransactionRunner.inTenant(tenantId, () -> {
            var now = clock.instant().atOffset(ZoneOffset.UTC);
            // The provider might have accepted an email before the worker stopped. Do not send it twice.
            jdbcClient
                    .sql("""
                    update campaign_recipients set status = 'FAILED', error_code = 'DELIVERY_UNKNOWN',
                        updated_at = :now, version = version + 1
                    where tenant_id = :tenant and status = 'SENDING' and attempted_at < :cutoff
                        and deleted_at is null
                    """)
                    .param("tenant", tenantId)
                    .param("now", now)
                    .param("cutoff", now.minus(15, ChronoUnit.MINUTES))
                    .update();
            return jdbcClient.sql("""
                    select id from campaign_recipients where tenant_id = ? and deleted_at is null and status = 'QUEUED'
                    order by send_at, id limit 2500
                    """).param(tenantId).query(UUID.class).list();
        });
    }
}
