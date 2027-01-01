package nz.co.fernwork.crm.campaigns.campaign;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.UUID;
import nz.co.fernwork.crm.sales.spi.CustomerMarketingService;
import nz.co.fernwork.crm.settings.spi.CampaignBrandingService;
import nz.co.fernwork.crm.shared.mail.DeliveryException;
import nz.co.fernwork.crm.shared.persistence.TenantTransactionRunner;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import org.jobrunr.jobs.annotations.Job;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
public class CampaignSendJob {
    private final JdbcClient jdbcClient;
    private final TenantTransactionRunner tenantTransactionRunner;
    private final CampaignRepository campaignRepository;
    private final CampaignRecipientRepository campaignRecipientRepository;
    private final MemberLookupService memberLookupService;
    private final CustomerMarketingService customerMarketingService;
    private final CampaignBrandingService campaignBrandingService;
    private final CampaignEmail campaignEmail;
    private final Clock clock;
    private final int dailyLimit;

    CampaignSendJob(
            JdbcClient jdbcClient,
            TenantTransactionRunner tenantTransactionRunner,
            CampaignRepository campaignRepository,
            CampaignRecipientRepository campaignRecipientRepository,
            MemberLookupService memberLookupService,
            CustomerMarketingService customerMarketingService,
            CampaignBrandingService campaignBrandingService,
            CampaignEmail campaignEmail,
            Clock clock,
            @Value("${crm.campaigns.email-daily-limit:2000}") int dailyLimit) {
        this.jdbcClient = jdbcClient;
        this.tenantTransactionRunner = tenantTransactionRunner;
        this.campaignRepository = campaignRepository;
        this.campaignRecipientRepository = campaignRecipientRepository;
        this.memberLookupService = memberLookupService;
        this.customerMarketingService = customerMarketingService;
        this.campaignBrandingService = campaignBrandingService;
        this.campaignEmail = campaignEmail;
        this.clock = clock;
        this.dailyLimit = dailyLimit;
    }

    @Job(name = "Send a campaign email")
    public void send(UUID tenantId, UUID recipientId) {
        // Commit the reservation first. A retry after uncertain provider acceptance must not send a duplicate.
        if (tenantTransactionRunner.inTenant(tenantId, () -> reserve(tenantId, recipientId))) {
            tenantTransactionRunner.inTenant(tenantId, () -> {
                deliver(tenantId, recipientId);
                return null;
            });
        }
    }

    private boolean reserve(UUID tenantId, UUID recipientId) {
        // The tenant row serializes reservations for the rolling limit across all campaigns and workers.
        var tenant = jdbcClient.sql("""
                select id from tenants where id = ? and deleted_at is null and status <> 'SUSPENDED' for no key update
                """).param(tenantId).query(UUID.class).optional();
        if (tenant.isEmpty()) {
            return false;
        }
        var recipient = campaignRecipientRepository
                .lock(recipientId)
                .filter(row -> row.status() == CampaignRecipientStatus.QUEUED);
        if (recipient.isEmpty()) {
            return false;
        }
        var now = clock.instant();
        int reserved = jdbcClient
                .sql("""
                with recent as (
                    select array(select instant from unnest(campaign_attempt_times) as instant
                                 where instant > :cutoff) as times
                    from tenants where id = :tenant
                )
                update tenants set campaign_attempt_times = array_append(recent.times, :now)
                from recent where id = :tenant and cardinality(recent.times) < :limit
                """)
                .param("tenant", tenantId)
                .param("cutoff", now.minus(Duration.ofDays(1)).atOffset(ZoneOffset.UTC))
                .param("now", now.atOffset(ZoneOffset.UTC))
                .param("limit", dailyLimit)
                .update();
        if (reserved == 0) {
            recipient.get().fail("DAILY_LIMIT");
            return false;
        }
        recipient.get().attempt(now);
        return true;
    }

    private void deliver(UUID tenantId, UUID recipientId) {
        var pending = campaignRecipientRepository.deliveryTarget(recipientId);
        if (pending.isEmpty()) {
            return;
        }
        var campaign = campaignRepository.lockForDelivery(pending.get().getCampaignId());
        // The customer is always locked before a recipient, the same order as a privacy purge or complaint.
        var contact = customerMarketingService.lockEmailContact(pending.get().getCustomerId());
        var locked = campaignRecipientRepository
                .lock(recipientId)
                .filter(row -> row.status() == CampaignRecipientStatus.SENDING);
        if (locked.isEmpty()) {
            return;
        }
        CampaignRecipient recipient = locked.get();
        boolean tenantActive =
                jdbcClient.sql("""
                select exists(select 1 from tenants where id = ? and deleted_at is null and status <> 'SUSPENDED')
                """).param(tenantId).query(Boolean.class).single();
        if (!tenantActive) {
            recipient.fail("NO_LONGER_ELIGIBLE");
            return;
        }
        if (campaign.isEmpty()
                || campaign.get().status() == CampaignStatus.PAUSED
                || campaign.get().status() == CampaignStatus.DRAFT) {
            recipient.fail("CAMPAIGN_PAUSED");
            return;
        }
        Campaign message = campaign.get();
        var owner = memberLookupService.findCampaignOwner(message.getOwnerId().orElseThrow());
        if (contact.isEmpty()
                || owner.isEmpty()
                || !owner.get().mayOpen(contact.get().ownerId(), contact.get().teamId())
                || !contact.get().subscribed()
                || !contact.get().address().filter(recipient.address()::equals).isPresent()) {
            recipient.fail("NO_LONGER_ELIGIBLE");
            return;
        }
        try {
            var branding = campaignBrandingService.current();
            campaignEmail.checkReady(message, branding);
            String replyTo = branding.inboxAddress().orElse(owner.get().email());
            String providerId = campaignEmail.send(
                    message, recipient, branding, contact.get().name(), replyTo);
            recipient.sent(providerId, clock.instant());
        } catch (DeliveryException e) {
            recipient.fail(e.retryable() ? "DELIVERY_UNKNOWN" : e.code());
        } catch (CrmException e) {
            recipient.fail(e.code().name());
        }
    }
}
