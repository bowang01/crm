package nz.co.fernwork.crm.settings.leadsource;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.leadsource.dto.CreateLeadSourceRequest;
import nz.co.fernwork.crm.settings.leadsource.dto.LeadSourceResponse;
import nz.co.fernwork.crm.settings.leadsource.dto.UpdateLeadSourceRequest;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.security.CurrentMember;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Manages the lead sources of the current tenant. */
@Service
public class LeadSourceService {

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.settings.leadsource.LeadSourceRow(
                source.id, source.name, source.kind, source.thirdParty, source.active, source.intakeKey, source.intakeMailKey, source.version)
            from LeadSource source""";

    private final LeadSourceRepository leadSourceRepository;
    private final LeadSourceUsage leadSourceUsage;
    private final EntityManager entityManager;
    private final CurrentUser currentUser;
    private final Clock clock;

    LeadSourceService(
            LeadSourceRepository leadSourceRepository,
            LeadSourceUsage leadSourceUsage,
            EntityManager entityManager,
            CurrentUser currentUser,
            Clock clock) {
        this.leadSourceRepository = leadSourceRepository;
        this.leadSourceUsage = leadSourceUsage;
        this.entityManager = entityManager;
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
        Map<UUID, Long> counts = member.mayManageSettings()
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
        CurrentMember member = currentUser.requireSettingsManager();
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
        CurrentMember member = currentUser.requireSettingsManager();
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
        CurrentMember member = currentUser.requireSettingsManager();
        LeadSource existing = find(id);
        existing.checkVersion(version);
        existing.replaceIntakeKey();
        leadSourceRepository.flush();
        long used = leadSourceUsage.countRecords(member.tenantId(), List.of(id)).getOrDefault(id, 0L);
        return toResponse(findRow(id), used, member);
    }

    /** One in use can only be hidden. The row is locked first, so no record can link to it meanwhile. */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.requireSettingsManager();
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
                .map(source -> new SourceLink(source.isThirdParty(), source.isActive()));
    }

    /** What a record linking to a source needs to know: whether it needs a privacy notice, and whether it is shown. */
    public record SourceLink(boolean thirdParty, boolean active) {}

    /** The sources a new tenant starts with (docs/database-schema.md, lead_sources). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createDefaultSources() {
        leadSourceRepository.save(new LeadSource("Phone enquiry", LeadSourceKind.MANUAL, false));
        leadSourceRepository.save(new LeadSource("Email", LeadSourceKind.MANUAL, false));
        leadSourceRepository.save(new LeadSource("Website", LeadSourceKind.MANUAL, false));
        leadSourceRepository.save(new LeadSource("Referral", LeadSourceKind.MANUAL, true));
        leadSourceRepository.save(new LeadSource("Event", LeadSourceKind.MANUAL, false));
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
        boolean manager = member.mayManageSettings();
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
                row.version());
    }
}
