package nz.co.fernwork.crm.settings.quotepackage;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import nz.co.fernwork.crm.settings.quotepackage.dto.CreateQuotePackageRequest;
import nz.co.fernwork.crm.settings.quotepackage.dto.QuotePackageLineRequest;
import nz.co.fernwork.crm.settings.quotepackage.dto.QuotePackageResponse;
import nz.co.fernwork.crm.settings.quotepackage.dto.QuotePackageResponse.PackageLine;
import nz.co.fernwork.crm.settings.quotepackage.dto.UpdateQuotePackageRequest;
import nz.co.fernwork.crm.settings.serviceitem.ServiceItemService;
import nz.co.fernwork.crm.shared.persistence.PagedQuery;
import nz.co.fernwork.crm.shared.security.CurrentUser;
import nz.co.fernwork.crm.shared.security.Permission;
import nz.co.fernwork.crm.shared.web.CrmException;
import nz.co.fernwork.crm.shared.web.ErrorCode;
import nz.co.fernwork.crm.shared.web.PageParams;
import nz.co.fernwork.crm.shared.web.dto.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages the standard quotes of the current tenant. */
@Service
public class QuotePackageService {

    private static final String SELECT_ROW = """
            select new nz.co.fernwork.crm.settings.quotepackage.QuotePackageRow(
                quotePackage.id, quotePackage.name, quotePackage.version)
            from QuotePackage quotePackage""";

    private static final String SELECT_LINES = """
            select new nz.co.fernwork.crm.settings.quotepackage.QuotePackageLineRow(
                line.packageId, line.serviceId, service.name, service.unit, service.unitPrice,
                service.active, line.quantity)
            from QuotePackageLine line join ServiceItem service on service.id = line.serviceId
            where line.packageId in :ids
            order by line.packageId, line.lineNo""";

    private final QuotePackageRepository quotePackageRepository;
    private final QuotePackageLineRepository quotePackageLineRepository;
    private final ServiceItemService serviceItemService;
    private final EntityManager entityManager;
    private final CurrentUser currentUser;
    private final Clock clock;

    QuotePackageService(
            QuotePackageRepository quotePackageRepository,
            QuotePackageLineRepository quotePackageLineRepository,
            ServiceItemService serviceItemService,
            EntityManager entityManager,
            CurrentUser currentUser,
            Clock clock) {
        this.quotePackageRepository = quotePackageRepository;
        this.quotePackageLineRepository = quotePackageLineRepository;
        this.serviceItemService = serviceItemService;
        this.entityManager = entityManager;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    /** Sorted by name, each with its lines. Every member reads them, to start a quote from one. */
    @Transactional(readOnly = true)
    public PageResponse<QuotePackageResponse> list(PageParams page) {
        currentUser.requireMember();
        var items = entityManager.createQuery(
                SELECT_ROW + " order by lower(quotePackage.name), quotePackage.id", QuotePackageRow.class);
        var count = entityManager.createQuery("select count(quotePackage) from QuotePackage quotePackage", Long.class);
        PageResponse<QuotePackageRow> rows = PagedQuery.page(items, count, page);
        Map<UUID, List<QuotePackageLineRow>> lines =
                findLines(rows.items().stream().map(QuotePackageRow::id).toList());
        List<QuotePackageResponse> responses = rows.items().stream()
                .map(row -> toResponse(row, lines.getOrDefault(row.id(), List.of())))
                .toList();
        return new PageResponse<>(responses, rows.page(), rows.pageSize(), rows.total());
    }

    /** Locks the services for share before linking to them (docs/architecture.md, "Settings rows in use"). */
    @Transactional
    public QuotePackageResponse create(CreateQuotePackageRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        String name = request.name().strip();
        if (quotePackageRepository.existsByName(name)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        checkServices(request.lines(), Set.of());
        QuotePackage created = quotePackageRepository.save(new QuotePackage(name));
        addLines(created.getId(), request.lines());
        quotePackageRepository.flush();
        return findResponse(created.getId());
    }

    /**
     * Locks the standard quote, then its services for share, and replaces its lines. The version goes
     * up even when only the lines change.
     */
    @Transactional
    public QuotePackageResponse update(UUID id, UpdateQuotePackageRequest request) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        QuotePackage existing = findAndLock(id);
        existing.checkVersion(request.version());
        String name = request.name().strip();
        if (quotePackageRepository.existsByNameOtherThan(name, id)) {
            throw new CrmException(ErrorCode.NAME_TAKEN);
        }
        List<QuotePackageLine> oldLines = quotePackageLineRepository.findByPackageId(id);
        checkServices(
                request.lines(),
                oldLines.stream().map(QuotePackageLine::getServiceId).collect(Collectors.toSet()));
        Instant now = clock.instant();
        oldLines.forEach(line -> line.delete(now));
        addLines(id, request.lines());
        existing.rename(name);
        entityManager.lock(existing, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
        quotePackageRepository.flush();
        return findResponse(id);
    }

    @Transactional
    public void delete(UUID id) {
        currentUser.require(Permission.MANAGE_SETTINGS);
        QuotePackage existing = findAndLock(id);
        Instant now = clock.instant();
        quotePackageLineRepository.findByPackageId(id).forEach(line -> line.delete(now));
        existing.delete(now);
    }

    /** Every service must be one of the tenant; a hidden one only when the standard quote had it. */
    private void checkServices(List<QuotePackageLineRequest> lines, Set<UUID> serviceIdsBefore) {
        Set<UUID> ids = lines.stream().map(QuotePackageLineRequest::serviceId).collect(Collectors.toSet());
        Map<UUID, Boolean> active = serviceItemService.lockForLines(ids);
        for (UUID id : ids) {
            Boolean shown = active.get(id);
            if (shown == null) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "Not a service of the tenant");
            }
            if (!shown && !serviceIdsBefore.contains(id)) {
                throw new CrmException(ErrorCode.VALIDATION_FAILED, "Hidden service");
            }
        }
    }

    private void addLines(UUID packageId, List<QuotePackageLineRequest> lines) {
        for (int i = 0; i < lines.size(); i++) {
            QuotePackageLineRequest line = lines.get(i);
            quotePackageLineRepository.save(new QuotePackageLine(packageId, line.serviceId(), i + 1, line.quantity()));
        }
    }

    private QuotePackage findAndLock(UUID id) {
        return quotePackageRepository.findAndLockById(id).orElseThrow(() -> new CrmException(ErrorCode.NOT_FOUND));
    }

    private QuotePackageResponse findResponse(UUID id) {
        QuotePackageRow row = entityManager
                .createQuery(SELECT_ROW + " where quotePackage.id = :id", QuotePackageRow.class)
                .setParameter("id", id)
                .getSingleResult();
        return toResponse(row, findLines(List.of(id)).getOrDefault(id, List.of()));
    }

    private Map<UUID, List<QuotePackageLineRow>> findLines(List<UUID> packageIds) {
        if (packageIds.isEmpty()) {
            return Map.of();
        }
        return entityManager
                .createQuery(SELECT_LINES, QuotePackageLineRow.class)
                .setParameter("ids", packageIds)
                .getResultStream()
                .collect(Collectors.groupingBy(QuotePackageLineRow::packageId));
    }

    private static QuotePackageResponse toResponse(QuotePackageRow row, List<QuotePackageLineRow> lines) {
        List<PackageLine> packageLines = lines.stream()
                .map(line -> new PackageLine(
                        line.serviceId(),
                        line.serviceName(),
                        Optional.ofNullable(line.unit()),
                        line.unitPrice(),
                        line.serviceActive(),
                        line.quantity(),
                        line.unitPrice().multiply(line.quantity()).setScale(2, RoundingMode.HALF_UP)))
                .toList();
        BigDecimal total =
                packageLines.stream().map(PackageLine::lineTotal).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        return new QuotePackageResponse(row.id(), row.name(), packageLines, total, row.version());
    }
}
