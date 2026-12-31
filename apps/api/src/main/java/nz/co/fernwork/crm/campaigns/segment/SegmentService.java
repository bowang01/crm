package nz.co.fernwork.crm.campaigns.segment;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.campaigns.segment.SegmentAudienceQueries.Counts;
import nz.co.fernwork.crm.campaigns.segment.SegmentAudienceQueries.Viewer;
import nz.co.fernwork.crm.campaigns.segment.dto.AudienceResponse;
import nz.co.fernwork.crm.campaigns.segment.dto.CreateSegmentRequest;
import nz.co.fernwork.crm.campaigns.segment.dto.SegmentResponse;
import nz.co.fernwork.crm.campaigns.segment.dto.SegmentRuleRequest;
import nz.co.fernwork.crm.campaigns.segment.dto.SegmentRuleResponse;
import nz.co.fernwork.crm.campaigns.segment.dto.UpdateSegmentRequest;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.shared.security.AccessScope;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.TenantProfileService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Segments of the current tenant, shared by the members whose role has the switch "use campaigns". The numbers
 * with a segment count only customers the member may open.
 */
@Service
public class SegmentService {

    private final SegmentRepository segmentRepository;
    private final SegmentQueries segmentQueries;
    private final SegmentAudienceQueries segmentAudienceQueries;
    private final SettingsLinkService settingsLinkService;
    private final TenantProfileService tenantProfileService;
    private final CurrentUser currentUser;
    private final Clock clock;
    private final JdbcClient jdbcClient;

    SegmentService(
            SegmentRepository segmentRepository,
            SegmentQueries segmentQueries,
            SegmentAudienceQueries segmentAudienceQueries,
            SettingsLinkService settingsLinkService,
            TenantProfileService tenantProfileService,
            CurrentUser currentUser,
            Clock clock,
            JdbcClient jdbcClient) {
        this.segmentRepository = segmentRepository;
        this.segmentQueries = segmentQueries;
        this.segmentAudienceQueries = segmentAudienceQueries;
        this.settingsLinkService = settingsLinkService;
        this.tenantProfileService = tenantProfileService;
        this.currentUser = currentUser;
        this.clock = clock;
        this.jdbcClient = jdbcClient;
    }

    @Transactional(readOnly = true)
    public PageResponse<SegmentResponse> list(PageParams page, Optional<String> q) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        PageResponse<Segment> segments = segmentQueries.list(page, q);
        return new PageResponse<>(
                segments.items().stream()
                        .map(segment -> response(segment, member))
                        .toList(),
                segments.page(),
                segments.pageSize(),
                segments.total());
    }

    @Transactional(readOnly = true)
    public SegmentResponse get(UUID id) {
        return response(find(id), currentUser.require(Permission.USE_CAMPAIGNS));
    }

    /** The numbers for a rule that is being written. */
    @Transactional(readOnly = true)
    public AudienceResponse preview(SegmentRuleRequest request) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        return audience(rule(request), member);
    }

    @Transactional
    public SegmentResponse create(CreateSegmentRequest request) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        String name = request.name().strip();
        if (segmentRepository.existsByName(name)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        SegmentRule rule = checkedRule(request.rule());
        Segment segment = segmentRepository.save(Segment.create(name, rule));
        segmentRepository.flush();
        return response(segment, member);
    }

    @Transactional
    public SegmentResponse update(UUID id, UpdateSegmentRequest request) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        Segment segment = find(id);
        segment.checkVersion(request.version());
        String name = request.name().strip();
        if (segmentRepository.existsByNameOtherThan(name, id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        segment.change(name, checkedRule(request.rule()));
        segmentRepository.flush();
        return response(segment, member);
    }

    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.require(Permission.USE_CAMPAIGNS);
        Segment segment = segmentRepository.lock(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        // A reference from any campaign in the tenant protects the shared segment.
        if (jdbcClient
                .sql("select exists (select 1 from campaigns where tenant_id = ? and segment_id = ?"
                        + " and deleted_at is null)")
                .params(member.tenantId(), id)
                .query(Boolean.class)
                .single()) {
            throw new CrmException(ErrorCode.IN_USE);
        }
        segment.delete(clock.instant());
        segmentRepository.flush();
    }

    /** A rule to save: what it links to must exist in the tenant. */
    private SegmentRule checkedRule(SegmentRuleRequest request) {
        SegmentRule rule = rule(request);
        boolean known = (rule.stageId() == null || settingsLinkService.lockCustomerStage(rule.stageId()))
                && (rule.sourceId() == null
                        || settingsLinkService.lockSource(rule.sourceId()).isPresent())
                && (rule.enquiryTypeId() == null
                        || settingsLinkService
                                .lockEnquiryType(rule.enquiryTypeId())
                                .isPresent());
        if (!known) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A condition names something the tenant does not have");
        }
        return rule;
    }

    private Segment find(UUID id) {
        return segmentRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    public void lockForCampaign(UUID id) {
        segmentRepository.lock(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    public CampaignAudience campaignAudience(
            UUID segmentId,
            Optional<UUID> campaignId,
            UUID tenantId,
            UUID ownerId,
            Optional<UUID> teamId,
            AccessScope scope,
            ZoneId zone) {
        Viewer viewer = new Viewer(tenantId, scope, ownerId, teamId.orElse(null));
        SegmentRule rule = find(segmentId).getRule();
        AudienceResponse counts = audience(rule, viewer, zone);
        long previous = campaignId
                .map(id -> segmentAudienceQueries.previouslyReached(
                        id, rule, viewer, LocalDate.now(clock.withZone(zone)), zone))
                .orElse(0L);
        return new CampaignAudience(counts, previous);
    }

    public record CampaignAudience(AudienceResponse audience, long previouslyReached) {}

    public List<CampaignMatch> campaignMatches(
            UUID campaignId,
            UUID segmentId,
            UUID tenantId,
            UUID ownerId,
            Optional<UUID> teamId,
            AccessScope scope,
            Instant evaluatedAt,
            ZoneId zone) {
        return segmentAudienceQueries
                .recipients(
                        campaignId,
                        find(segmentId).getRule(),
                        new Viewer(tenantId, scope, ownerId, teamId.orElse(null)),
                        evaluatedAt.atZone(zone).toLocalDate(),
                        zone)
                .stream()
                .map(row -> new CampaignMatch(row.customerId(), row.address(), row.anchorAt()))
                .toList();
    }

    public record CampaignMatch(UUID customerId, String address, Optional<Instant> anchorAt) {}

    private AudienceResponse audience(SegmentRule rule, CurrentMember member) {
        ZoneId zone = ZoneId.of(tenantProfileService.current().timeZone());
        Viewer viewer = new Viewer(
                member.tenantId(),
                member.admin() ? AccessScope.ALL : member.scope(),
                member.userId(),
                member.teamId().orElse(null));
        return audience(rule, viewer, zone);
    }

    private AudienceResponse audience(SegmentRule rule, Viewer viewer, ZoneId zone) {
        Counts counts = segmentAudienceQueries.count(rule, viewer, LocalDate.now(clock.withZone(zone)), zone);
        return new AudienceResponse(
                counts.matched(), counts.receiving(), counts.unsubscribed(), counts.notAsked(), counts.noAddress());
    }

    private SegmentResponse response(Segment segment, CurrentMember member) {
        SegmentRule rule = segment.getRule();
        return new SegmentResponse(
                segment.getId(),
                segment.getName(),
                new SegmentRuleResponse(
                        rule.who(),
                        Optional.ofNullable(rule.stageId()),
                        Optional.ofNullable(rule.completed()),
                        Optional.ofNullable(rule.since()),
                        Optional.ofNullable(rule.sourceId()),
                        Optional.ofNullable(rule.enquiryTypeId()),
                        Optional.ofNullable(rule.city())),
                audience(rule, member),
                segment.getVersion());
    }

    private static SegmentRule rule(SegmentRuleRequest request) {
        return new SegmentRule(
                request.who(),
                value(request.stageId()),
                value(request.completed()),
                value(request.since()),
                value(request.sourceId()),
                value(request.enquiryTypeId()),
                value(request.city()));
    }

    /** An optional field of a request, which may also be left out, as the stored rule keeps it. */
    private static <T> T value(Optional<T> field) {
        return Objects.requireNonNullElse(field, Optional.<T>empty()).orElse(null);
    }
}
