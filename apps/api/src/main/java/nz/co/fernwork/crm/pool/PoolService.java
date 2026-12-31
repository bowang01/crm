package nz.co.fernwork.crm.pool;

import java.time.Clock;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import nz.co.fernwork.crm.pool.PoolEnquiryQueries.Filter;
import nz.co.fernwork.crm.pool.dto.PoolEnquiryResponse;
import nz.co.fernwork.crm.pool.dto.PoolEnquiryResponse.PoolRefResponse;
import nz.co.fernwork.crm.pool.dto.PoolSummaryResponse;
import nz.co.fernwork.crm.pool.spi.PoolTakeService.EnquiryForLead;
import nz.co.fernwork.crm.pool.spi.PoolTakeService.Taken;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService;
import nz.co.fernwork.crm.settings.spi.SettingsLinkService.LinkedSource;
import nz.co.fernwork.crm.shared.audit.AuditLogService;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The pool of the current tenant for members whose role has the switch "use the pool": list, details,
 * the number waiting, discarding, and taking an enquiry into a lead (called by the lead service through
 * pool.spi). Every open enquiry is visible to them, whatever their access scope, because nobody owns it.
 */
@Service
public class PoolService {

    private final PoolEnquiryRepository poolEnquiryRepository;
    private final PoolEnquiryQueries poolEnquiryQueries;
    private final AuditLogService auditLogService;
    private final SettingsLinkService settingsLinkService;
    private final CurrentUser currentUser;
    private final Clock clock;

    PoolService(
            PoolEnquiryRepository poolEnquiryRepository,
            PoolEnquiryQueries poolEnquiryQueries,
            AuditLogService auditLogService,
            SettingsLinkService settingsLinkService,
            CurrentUser currentUser,
            Clock clock) {
        this.poolEnquiryRepository = poolEnquiryRepository;
        this.poolEnquiryQueries = poolEnquiryQueries;
        this.auditLogService = auditLogService;
        this.settingsLinkService = settingsLinkService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<PoolEnquiryResponse> listOpen(
            Optional<String> q, Optional<UUID> sourceId, Optional<UUID> enquiryTypeId, PageParams page) {
        currentUser.require(Permission.USE_POOL);
        PageResponse<PoolEnquiryRow> rows = poolEnquiryQueries.listOpen(new Filter(q, sourceId, enquiryTypeId), page);
        return new PageResponse<>(
                rows.items().stream().map(PoolService::response).toList(), rows.page(), rows.pageSize(), rows.total());
    }

    @Transactional(readOnly = true)
    public PoolEnquiryResponse get(UUID id) {
        currentUser.require(Permission.USE_POOL);
        return response(poolEnquiryQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND)));
    }

    @Transactional(readOnly = true)
    public PoolSummaryResponse summary() {
        currentUser.require(Permission.USE_POOL);
        return new PoolSummaryResponse(poolEnquiryQueries.countOpen());
    }

    /** Spam, a wrong number or a duplicate. Final; goes to the audit log without personal values. */
    @Transactional
    public void discard(UUID id, int version) {
        CurrentMember member = currentUser.require(Permission.USE_POOL);
        PoolEnquiry enquiry = findAndLock(id);
        enquiry.checkVersion(version);
        enquiry.discard(member.userId(), clock.instant());
        poolEnquiryRepository.flush();
        auditLogService.recordDelete(member.userId(), "pool_enquiries", id);
    }

    /**
     * Marks the open enquiry as taken by the lead just written, in the lead's transaction. The lead must
     * keep the source of the enquiry. A colleague who was first makes this fail with CONFLICT.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Taken takeForLead(UUID id, UUID sourceId, UUID leadId, boolean automatic) {
        CurrentMember member = automatic ? requireAssignee(sourceId) : currentUser.require(Permission.USE_POOL);
        PoolEnquiry enquiry = findAndLock(id);
        if (!enquiry.getSourceId().equals(sourceId)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "A lead from the pool keeps the source of the enquiry");
        }
        enquiry.take(leadId, member.userId(), clock.instant());
        poolEnquiryRepository.flush();
        return new Taken(enquiry.isConsentEmail(), enquiry.isConsentSms(), enquiry.getConversationId());
    }

    /**
     * What a lead made from the open enquiry in one step gets (claiming or automatic assignment). Read without a
     * lock: the lead is written first and takeForLead locks the enquiry after it (docs/architecture.md, "Records of
     * one customer"). Claiming needs the switch "use the pool"; automatic assignment runs only as the member the
     * source assigns to. CONFLICT when it was taken or discarded.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public EnquiryForLead forLead(UUID id, boolean automatic) {
        if (!automatic) {
            currentUser.require(Permission.USE_POOL);
        }
        PoolEnquiryRow row = poolEnquiryQueries.find(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (automatic) {
            requireAssignee(row.sourceId());
        }
        if (row.status() != PoolEnquiryStatus.OPEN) {
            throw new CrmException(ErrorCode.CONFLICT, "The enquiry was already taken or discarded");
        }
        Optional<UUID> defaultType =
                settingsLinkService.lockSource(row.sourceId()).flatMap(LinkedSource::defaultEnquiryTypeId);
        return new EnquiryForLead(
                row.sourceId(),
                Optional.ofNullable(row.sourceDetail()),
                Optional.ofNullable(row.enquiryTypeId()).or(() -> defaultType),
                PoolLeadNames.of(row.sourceDetail(), row.name()),
                row.name(),
                Optional.ofNullable(row.companyName()),
                Optional.ofNullable(row.phone()),
                Optional.ofNullable(row.email()),
                Optional.ofNullable(row.message()));
    }

    /** The open enquiries of these conversations; the shared inbox marks them "In the pool". */
    @Transactional(propagation = Propagation.MANDATORY)
    public Set<UUID> conversationsInPool(Collection<UUID> conversationIds) {
        return conversationIds.isEmpty() ? Set.of() : poolEnquiryQueries.openConversations(conversationIds);
    }

    /** The member the source gives its enquiries to automatically; FORBIDDEN for anybody else. */
    private CurrentMember requireAssignee(UUID sourceId) {
        CurrentMember member = currentUser.requireMember();
        boolean assignee = settingsLinkService
                .lockSource(sourceId)
                .flatMap(LinkedSource::autoAssignTo)
                .filter(member.userId()::equals)
                .isPresent();
        if (!assignee) {
            throw new CrmException(ErrorCode.FORBIDDEN);
        }
        return member;
    }

    private PoolEnquiry findAndLock(UUID id) {
        return poolEnquiryRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private static PoolEnquiryResponse response(PoolEnquiryRow row) {
        return new PoolEnquiryResponse(
                row.id(),
                new PoolRefResponse(row.sourceId(), row.sourceName()),
                Optional.ofNullable(row.sourceDetail()),
                row.enquiryTypeId() == null
                        ? Optional.empty()
                        : Optional.of(new PoolRefResponse(row.enquiryTypeId(), row.enquiryTypeName())),
                row.name(),
                Optional.ofNullable(row.companyName()),
                Optional.ofNullable(row.phone()),
                Optional.ofNullable(row.email()),
                Optional.ofNullable(row.message()),
                row.privacyNoticeStatus(),
                row.status(),
                row.createdAt(),
                row.version(),
                row.consentEmail(),
                row.consentSms(),
                Optional.ofNullable(row.conversationId()));
    }
}
