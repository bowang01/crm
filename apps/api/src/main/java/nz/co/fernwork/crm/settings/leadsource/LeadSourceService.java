package nz.co.fernwork.crm.settings.leadsource;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.enquirytype.EnquiryTypeService;
import nz.co.fernwork.crm.settings.leadsource.dto.ChangeAssignmentRequest;
import nz.co.fernwork.crm.settings.leadsource.dto.CreateLeadSourceRequest;
import nz.co.fernwork.crm.settings.leadsource.dto.LeadSourceResponse;
import nz.co.fernwork.crm.settings.leadsource.dto.UpdateLeadSourceRequest;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import nz.co.fernwork.crm.tenancy.spi.MemberLookupService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the lead sources of the current tenant. */
@Service
public class LeadSourceService {

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.settings.leadsource.LeadSourceRow(
                source.id, source.name, source.kind, source.thirdParty, source.active, source.intakeKey, source.intakeMailKey,
                source.assignMode, source.assignToUserId, source.defaultEnquiryTypeId, source.version)
            from LeadSource source""";

    private final LeadSourceRepository leadSourceRepository;
    private final LeadSourceUsage leadSourceUsage;
    private final EntityManager entityManager;
    private final EnquiryTypeService enquiryTypeService;
    private final MemberLookupService memberLookupService;
    private final CurrentUser currentUser;
    private final Clock clock;

    LeadSourceService(
            LeadSourceRepository leadSourceRepository,
            LeadSourceUsage leadSourceUsage,
            EntityManager entityManager,
            EnquiryTypeService enquiryTypeService,
            MemberLookupService memberLookupService,
            CurrentUser currentUser,
            Clock clock) {
        this.leadSourceRepository = leadSourceRepository;
        this.leadSourceUsage = leadSourceUsage;
        this.entityManager = entityManager;
        this.enquiryTypeService = enquiryTypeService;
        this.memberLookupService = memberLookupService;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Sorted by name; with active given, only the shown or only the hidden ones. Whether a row is in use,
     * and how many records use it, only members who may change the settings get.
     */
    @Transactional(readOnly = true)
    public PageResponse<LeadSourceResponse> list(Optional<Boolean> active, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        String where = active.isPresent() ? " where source.active = :active" : "";
        var items = entityManager.createQuery(
                SELECT_ROW + where + " order by lower(source.name), source.id", LeadSourceRow.class);
        var count = entityManager.createQuery("select count(source) from LeadSource source" + where, Long.class);
        active.ifPresent(value -> {
            items.setParameter("active", value);
            count.setParameter("active", value);
        });
        PageResponse<LeadSourceRow> rows = PagedQuery.page(items, count, page);
        Map<UUID, Long> counts = member.may(Permission.MANAGE_SETTINGS)
                ? leadSourceUsage.countRecords(
                        member.tenantId(),
                        rows.items().stream().map(LeadSourceRow::id).toList())
                : Map.of();
        List<LeadSourceResponse> responses = rows.items().stream()
                .map(row -> toResponse(row, counts.getOrDefault(row.id(), 0L), member))
                .toList();
        return new PageResponse<>(responses, rows.page(), rows.pageSize(), rows.total());
    }

    @Transactional
    public LeadSourceResponse create(CreateLeadSourceRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        String name = request.name().strip();
        if (leadSourceRepository.existsByName(name)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        LeadSource created = leadSourceRepository.save(new LeadSource(name, request.kind(), request.thirdParty()));
        leadSourceRepository.flush();
        // A new row is not used yet
        return toResponse(findRow(created.getId()), 0L, member);
    }

    @Transactional
    public LeadSourceResponse update(UUID id, UpdateLeadSourceRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        LeadSource existing = find(id);
        existing.checkVersion(request.version());
        String name = request.name().strip();
        if (leadSourceRepository.existsByNameOtherThan(name, id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        existing.change(name, request.thirdParty(), request.active());
        leadSourceRepository.flush();
        long used = leadSourceUsage.countRecords(member.tenantId(), List.of(id)).getOrDefault(id, 0L);
        return toResponse(findRow(id), used, member);
    }

    /**
     * A new key for the intake address of a website or platform source. The old address stops working at
     * once. Needs a version, so two members do not replace it blindly on top of each other.
     */
    @Transactional
    public LeadSourceResponse replaceIntakeKey(UUID id, int version) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        LeadSource existing = find(id);
        existing.checkVersion(version);
        existing.replaceIntakeKey();
        leadSourceRepository.flush();
        long used = leadSourceUsage.countRecords(member.tenantId(), List.of(id)).getOrDefault(id, 0L);
        return toResponse(findRow(id), used, member);
    }

    /**
     * How the source's pool enquiries are assigned. The member must be active and the enquiry type shown; both are
     * locked for share, so neither changes before this is written. Changes only enquiries that arrive later.
     */
    @Transactional
    public LeadSourceResponse changeAssignment(UUID id, ChangeAssignmentRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        LeadSource existing =
                leadSourceRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        existing.checkVersion(request.version());
        Optional<UUID> toUserId = orEmpty(request.assignToUserId());
        Optional<UUID> enquiryTypeId = orEmpty(request.defaultEnquiryTypeId());
        if (request.assignMode() == AssignMode.AUTO
                && toUserId.flatMap(memberLookupService::lockActiveMember).isEmpty()) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The member is not active");
        }
        if (enquiryTypeId.isPresent()
                && !enquiryTypeService.lockForLink(enquiryTypeId.get()).orElse(false)) {
            throw new CrmException(ErrorCode.VALIDATION_FAILED, "The enquiry type is hidden or gone");
        }
        existing.assign(request.assignMode(), toUserId, enquiryTypeId);
        leadSourceRepository.flush();
        long used = leadSourceUsage.countRecords(member.tenantId(), List.of(id)).getOrDefault(id, 0L);
        return toResponse(findRow(id), used, member);
    }

    /** One in use can only be hidden. The row is locked first, so no record can link to it meanwhile. */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        LeadSource existing =
                leadSourceRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!leadSourceUsage.countRecords(member.tenantId(), List.of(id)).isEmpty()) {
            throw new CrmException(ErrorCode.IN_USE);
        }
        existing.delete(clock.instant());
    }

    /**
     * Locks the source for share before a customer or lead links to it ("Settings rows in use",
     * docs/architecture.md). Empty when it does not exist in the tenant.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<SourceLink> lockForLink(UUID id) {
        return leadSourceRepository
                .findAndLockSharedById(id)
                .map(source -> new SourceLink(
                        source.isThirdParty(),
                        source.isActive(),
                        source.getAssignMode() == AssignMode.AUTO ? source.getAssignToUserId() : Optional.empty(),
                        source.getDefaultEnquiryTypeId(),
                        source.isPlatform()));
    }

    /**
     * What a record linking to a source needs to know: whether it needs a privacy notice, whether it is shown, the
     * member its pool enquiries go to automatically (empty for MANUAL), the enquiry type a lead made from an
     * enquiry that names none gets, and whether it is a platform source (only those take ad leads).
     */
    public record SourceLink(
            boolean thirdParty,
            boolean active,
            Optional<UUID> autoAssignTo,
            Optional<UUID> defaultEnquiryTypeId,
            boolean platform) {}

    private static <T> Optional<T> orEmpty(Optional<T> value) {
        return value == null ? Optional.empty() : value;
    }

    /** Whether the source exists, is active and is one members choose by hand (MANUAL). */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean isActiveManual(UUID id) {
        return leadSourceRepository
                .findById(id)
                .filter(source -> source.isActive() && source.getKind() == LeadSourceKind.MANUAL)
                .isPresent();
    }

    /**
     * The sources a new tenant starts with (docs/database-schema.md, lead_sources); returns the id of "Email",
     * the source of leads made from inbox mail.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID createDefaultSources() {
        leadSourceRepository.save(new LeadSource("Website", LeadSourceKind.WEBSITE, false));
        leadSourceRepository.save(new LeadSource("Google Ads", LeadSourceKind.PLATFORM, true));
        leadSourceRepository.save(new LeadSource("Facebook", LeadSourceKind.PLATFORM, true));
        leadSourceRepository.save(new LeadSource("Instagram", LeadSourceKind.PLATFORM, true));
        leadSourceRepository.save(new LeadSource("Referral", LeadSourceKind.MANUAL, true));
        leadSourceRepository.save(new LeadSource("Phone enquiry", LeadSourceKind.MANUAL, false));
        LeadSource email = leadSourceRepository.save(new LeadSource("Email", LeadSourceKind.MANUAL, false));
        leadSourceRepository.save(new LeadSource("Event", LeadSourceKind.MANUAL, false));
        leadSourceRepository.save(new LeadSource("Other", LeadSourceKind.MANUAL, false));
        return email.getId();
    }

    private LeadSource find(UUID id) {
        return leadSourceRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private LeadSourceRow findRow(UUID id) {
        return entityManager
                .createQuery(SELECT_ROW + " where source.id = :id", LeadSourceRow.class)
                .setParameter("id", id)
                .getSingleResult();
    }

    private static LeadSourceResponse toResponse(LeadSourceRow row, long count, CurrentMember member) {
        boolean manager = member.may(Permission.MANAGE_SETTINGS);
        return new LeadSourceResponse(
                row.id(),
                row.name(),
                row.kind(),
                row.thirdParty(),
                row.active(),
                manager ? Optional.of(count > 0) : Optional.empty(),
                manager ? Optional.of(count) : Optional.empty(),
                manager ? Optional.ofNullable(row.intakeKey()) : Optional.empty(),
                manager ? Optional.ofNullable(row.intakeMailKey()) : Optional.empty(),
                row.assignMode(),
                Optional.ofNullable(row.assignToUserId()),
                Optional.ofNullable(row.defaultEnquiryTypeId()),
                row.version());
    }
}
