package nz.co.fernwork.crm.settings.enquirytype;

import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import nz.co.fernwork.crm.settings.enquirytype.dto.CreateEnquiryTypeRequest;
import nz.co.fernwork.crm.settings.enquirytype.dto.EnquiryTypeResponse;
import nz.co.fernwork.crm.settings.enquirytype.dto.UpdateEnquiryTypeRequest;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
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

/** Manages the enquiry types of the current tenant. */
@Service
public class EnquiryTypeService {

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.settings.enquirytype.EnquiryTypeRow(
                enquiryType.id, enquiryType.name, enquiryType.active, enquiryType.version)
            from EnquiryType enquiryType""";

    private final EnquiryTypeRepository enquiryTypeRepository;
    private final EnquiryTypeUsage enquiryTypeUsage;
    private final EntityManager entityManager;
    private final CurrentUser currentUser;
    private final Clock clock;

    EnquiryTypeService(
            EnquiryTypeRepository enquiryTypeRepository,
            EnquiryTypeUsage enquiryTypeUsage,
            EntityManager entityManager,
            CurrentUser currentUser,
            Clock clock) {
        this.enquiryTypeRepository = enquiryTypeRepository;
        this.enquiryTypeUsage = enquiryTypeUsage;
        this.entityManager = entityManager;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /**
     * Sorted by name; with active given, only the shown or only the hidden ones. Whether a row is in use,
     * and how many records use it, only members who may change the settings get.
     */
    @Transactional(readOnly = true)
    public PageResponse<EnquiryTypeResponse> list(Optional<Boolean> active, PageParams page) {
        CurrentMember member = currentUser.requireMember();
        String where = active.isPresent() ? " where enquiryType.active = :active" : "";
        var items = entityManager.createQuery(
                SELECT_ROW + where + " order by lower(enquiryType.name), enquiryType.id", EnquiryTypeRow.class);
        var count =
                entityManager.createQuery("select count(enquiryType) from EnquiryType enquiryType" + where, Long.class);
        active.ifPresent(value -> {
            items.setParameter("active", value);
            count.setParameter("active", value);
        });
        PageResponse<EnquiryTypeRow> rows = PagedQuery.page(items, count, page);
        Map<UUID, Long> counts = member.may(Permission.MANAGE_SETTINGS)
                ? enquiryTypeUsage.countRecords(
                        member.tenantId(),
                        rows.items().stream().map(EnquiryTypeRow::id).toList())
                : Map.of();
        List<EnquiryTypeResponse> responses = rows.items().stream()
                .map(row -> toResponse(row, counts.getOrDefault(row.id(), 0L), member))
                .toList();
        return new PageResponse<>(responses, rows.page(), rows.pageSize(), rows.total());
    }

    @Transactional
    public EnquiryTypeResponse create(CreateEnquiryTypeRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        String name = request.name().strip();
        if (enquiryTypeRepository.existsByName(name)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        EnquiryType created = enquiryTypeRepository.save(new EnquiryType(name));
        enquiryTypeRepository.flush();
        // A new row is not used yet
        return toResponse(findRow(created.getId()), 0L, member);
    }

    @Transactional
    public EnquiryTypeResponse update(UUID id, UpdateEnquiryTypeRequest request) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        EnquiryType existing = find(id);
        existing.checkVersion(request.version());
        String name = request.name().strip();
        if (enquiryTypeRepository.existsByNameOtherThan(name, id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        existing.change(name, request.active());
        enquiryTypeRepository.flush();
        long used =
                enquiryTypeUsage.countRecords(member.tenantId(), List.of(id)).getOrDefault(id, 0L);
        return toResponse(findRow(id), used, member);
    }

    /** One in use can only be hidden. The row is locked first, so no record can link to it meanwhile. */
    @Transactional
    public void delete(UUID id) {
        CurrentMember member = currentUser.require(Permission.MANAGE_SETTINGS);
        EnquiryType existing =
                enquiryTypeRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
        if (!enquiryTypeUsage.countRecords(member.tenantId(), List.of(id)).isEmpty()) {
            throw new CrmException(ErrorCode.IN_USE);
        }
        existing.delete(clock.instant());
    }

    /**
     * Locks the enquiry type for share before a customer or lead links to it ("Settings rows in use",
     * docs/architecture.md). Empty when it does not exist in the tenant; otherwise whether it is shown.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Boolean> lockForLink(UUID id) {
        return enquiryTypeRepository.findAndLockSharedById(id).map(EnquiryType::isActive);
    }

    /** The shown type with this name (case ignored), locked for share; empty when there is none. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<UUID> lockShownByName(String name) {
        return enquiryTypeRepository.findAndLockSharedShownByName(name).map(EnquiryType::getId);
    }

    /** The types a new tenant starts with (docs/database-schema.md, enquiry_types). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void createDefaultTypes() {
        for (String name : List.of("Installation", "Maintenance", "Repair", "Quote request", "Other")) {
            enquiryTypeRepository.save(new EnquiryType(name));
        }
    }

    private EnquiryType find(UUID id) {
        return enquiryTypeRepository.findById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private EnquiryTypeRow findRow(UUID id) {
        return entityManager
                .createQuery(SELECT_ROW + " where enquiryType.id = :id", EnquiryTypeRow.class)
                .setParameter("id", id)
                .getSingleResult();
    }

    private static EnquiryTypeResponse toResponse(EnquiryTypeRow row, long count, CurrentMember member) {
        boolean manager = member.may(Permission.MANAGE_SETTINGS);
        return new EnquiryTypeResponse(
                row.id(),
                row.name(),
                row.active(),
                manager ? Optional.of(count > 0) : Optional.empty(),
                manager ? Optional.of(count) : Optional.empty(),
                row.version());
    }
}
