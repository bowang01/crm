package nz.co.fernwork.crm.campaigns.campaign;

import java.time.Clock;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.campaign.dto.CampaignAudienceResponse;
import nz.co.fernwork.crm.campaigns.campaign.dto.CampaignRecipientResponse;
import nz.co.fernwork.crm.campaigns.campaign.dto.CampaignResponse;
import nz.co.fernwork.crm.campaigns.campaign.dto.ChangeCampaignScheduleRequest;
import nz.co.fernwork.crm.campaigns.campaign.dto.SaveCampaignRequest;
import nz.co.fernwork.crm.campaigns.segment.SegmentService;
import nz.co.fernwork.crm.settings.spi.CampaignBrandingService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService.CampaignOwner;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class CampaignService {
    private final CampaignRepository campaignRepository;
    private final CampaignRecipientRepository campaignRecipientRepository;
    private final CampaignQueries campaignQueries;
    private final CurrentUser currentUser;
    private final MemberLookupService memberLookupService;
    private final TenantProfileService tenantProfileService;
    private final SegmentService segmentService;
    private final CampaignBrandingService campaignBrandingService;
    private final CampaignEmail campaignEmail;
    private final Clock clock;
    private final JdbcClient jdbcClient;

    CampaignService(
            CampaignRepository campaignRepository,
            CampaignRecipientRepository campaignRecipientRepository,
            CampaignQueries campaignQueries,
            CurrentUser currentUser,
            MemberLookupService memberLookupService,
            TenantProfileService tenantProfileService,
            SegmentService segmentService,
            CampaignBrandingService campaignBrandingService,
            CampaignEmail campaignEmail,
            Clock clock,
            JdbcClient jdbcClient) {
        this.campaignRepository = campaignRepository;
        this.campaignRecipientRepository = campaignRecipientRepository;
        this.campaignQueries = campaignQueries;
        this.currentUser = currentUser;
        this.memberLookupService = memberLookupService;
        this.tenantProfileService = tenantProfileService;
        this.segmentService = segmentService;
        this.campaignBrandingService = campaignBrandingService;
        this.campaignEmail = campaignEmail;
        this.clock = clock;
        this.jdbcClient = jdbcClient;
    }

    @Transactional(readOnly = true)
    PageResponse<CampaignResponse> list(PageParams page) {
        currentUser.require(Permission.USE_CAMPAIGNS);
        var rows = campaignQueries.list(page);
        return new PageResponse<>(
                rows.items().stream().map(CampaignService::response).toList(),
                rows.page(),
                rows.pageSize(),
                rows.total());
    }

    @Transactional(readOnly = true)
    CampaignResponse get(UUID id) {
        currentUser.require(Permission.USE_CAMPAIGNS);
        return response(find(id));
    }

    @Transactional(readOnly = true)
    PageResponse<CampaignRecipientResponse> recipients(UUID id, PageParams page) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        find(id);
        return campaignQueries.recipients(id, member, page);
    }

    @Transactional(readOnly = true)
    CampaignAudienceResponse preview(UUID segmentId, Optional<UUID> campaignId) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        UUID ownerId = campaignId.map(this::find).flatMap(Campaign::getOwnerId).orElse(member.userId());
        CampaignOwner owner = owner(ownerId);
        var preview = segmentService.campaignAudience(
                segmentId, campaignId, member.tenantId(), ownerId, owner.teamId(), owner.scope(), zone());
        return new CampaignAudienceResponse(preview.audience(), preview.previouslyReached());
    }

    @Transactional
    CampaignResponse create(SaveCampaignRequest request) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        var active = memberLookupService
                .lockActiveMember(member.userId())
                .orElseThrow(() -> new CrmException(ErrorCode.FORBIDDEN));
        Campaign campaign = new Campaign(member.userId(), active.teamId());
        edit(campaign, request);
        campaignRepository.save(campaign);
        campaignRepository.flush();
        return response(campaign);
    }

    @Transactional
    CampaignResponse update(UUID id, SaveCampaignRequest request) {
        currentUser.require(Permission.USE_CAMPAIGNS);
        if (request.version() == null) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED);
        }
        Campaign campaign = lock(id, request.version());
        if (campaignRecipientRepository.hasPending(id)) {
            throw new CrmException(ErrorCode.CAMPAIGN_SEND_IN_PROGRESS);
        }
        edit(campaign, request);
        campaignRepository.flush();
        return response(campaign);
    }

    @Transactional
    CampaignResponse changeSchedule(UUID id, ChangeCampaignScheduleRequest request) {
        currentUser.require(Permission.USE_CAMPAIGNS);
        Campaign campaign = lock(id, request.version());
        if (request.pause()) {
            campaign.pause();
            jdbcClient
                    .sql("""
                    update campaign_recipients set status = 'FAILED', error_code = 'CAMPAIGN_PAUSED',
                        updated_at = :now, version = version + 1
                    where tenant_id = :tenant and campaign_id = :campaign and deleted_at is null
                        and status in ('QUEUED', 'SENDING')
                    """)
                    .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                    .param("tenant", campaign.getTenantId())
                    .param("campaign", id)
                    .update();
        } else {
            schedule(campaign);
        }
        campaignRepository.flush();
        return response(campaign);
    }

    private void edit(Campaign campaign, SaveCampaignRequest request) {
        segmentService.lockForCampaign(request.segmentId());
        campaign.edit(
                request.name().strip(),
                request.segmentId(),
                Optional.ofNullable(request.subject()).map(String::strip),
                Optional.ofNullable(request.body()),
                request.repeatEvery(),
                Optional.ofNullable(request.firstSendAt()));
        if (Boolean.TRUE.equals(request.schedule())) {
            schedule(campaign);
        }
    }

    private void schedule(Campaign campaign) {
        owner(campaign.getOwnerId().orElseThrow());
        campaignEmail.checkReady(campaign, campaignBrandingService.current());
        campaign.schedule(clock.instant(), zone());
    }

    private CampaignOwner owner(UUID id) {
        return memberLookupService.findCampaignOwner(id).orElseThrow(() -> new CrmException(ErrorCode.FORBIDDEN));
    }

    private ZoneId zone() {
        return ZoneId.of(tenantProfileService.current().timeZone());
    }

    private Campaign find(UUID id) {
        return campaignRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private Campaign lock(UUID id, int version) {
        Campaign campaign = campaignRepository.lock(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        campaign.checkVersion(version);
        return campaign;
    }

    private static CampaignResponse response(Campaign campaign) {
        return new CampaignResponse(
                campaign.getId(),
                campaign.name(),
                campaign.segmentId(),
                campaign.getOwnerId().orElseThrow(),
                campaign.subject(),
                campaign.body(),
                campaign.status(),
                campaign.repeatEvery(),
                campaign.firstSendAt(),
                campaign.nextSendAt(),
                campaign.getVersion());
    }
}
